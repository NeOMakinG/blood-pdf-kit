import Foundation
import PDFKit
import CoreGraphics
#if canImport(UIKit)
import UIKit
#endif
#if canImport(ImageIO)
import ImageIO
import UniformTypeIdentifiers
#endif

public enum PdfError: Error, Equatable {
    case notFound, invalidPdf, locked, wrongPassword, badHandle, badPage, renderFailed, writeFailed, badArgument
    public var code: String {
        switch self {
        case .notFound: return "E_NOT_FOUND"
        case .invalidPdf: return "E_INVALID_PDF"
        case .locked: return "E_LOCKED"
        case .wrongPassword: return "E_WRONG_PASSWORD"
        case .badHandle: return "E_BAD_HANDLE"
        case .badPage: return "E_BAD_PAGE"
        case .renderFailed: return "E_RENDER"
        case .writeFailed: return "E_WRITE"
        case .badArgument: return "E_ARG"
        }
    }
}

public struct SearchHit: Equatable {
    public let page: Int
    /// PDFKit page space: unrotated, origin at the page's media box (not the render bitmap space).
    public let rect: CGRect
    public let snippet: String
}

public struct OutlineItem: Equatable {
    public let title: String
    public let page: Int?
    public let children: [OutlineItem]
}

public struct FormField: Equatable {
    public let page: Int
    public let name: String
    public let type: String   // text | button | choice | signature | unknown
    public let value: String?
}

/// Handle table over PDFKit documents. Every operation is serialized on one lock, because PDFDocument/PDFPage are not thread-safe.
public final class PdfEngine {
    private var docs: [Int: PDFDocument] = [:]
    private var next = 1
    private let lock = NSLock()
    private let opLock = NSRecursiveLock()
    private static let isoFormatter = ISO8601DateFormatter()
    public static let maxRenderPixels = 64_000_000
    public static let maxRenderWidth = 16_384

    public init() {}

    // MARK: lifecycle
    public func open(path: String, password: String? = nil) throws -> Int {
        guard FileManager.default.fileExists(atPath: path) else { throw PdfError.notFound }
        guard let d = PDFDocument(url: URL(fileURLWithPath: path)) else { throw PdfError.invalidPdf }
        return try register(d, password: password)
    }

    public func open(data: Data, password: String? = nil) throws -> Int {
        guard let d = PDFDocument(data: data) else { throw PdfError.invalidPdf }
        return try register(d, password: password)
    }

    private func register(_ d: PDFDocument, password: String?) throws -> Int {
        if d.isLocked {
            guard let pw = password else { throw PdfError.locked }
            if !d.unlock(withPassword: pw) { throw PdfError.wrongPassword }
        }
        lock.lock(); defer { lock.unlock() }
        let h = next; next += 1; docs[h] = d
        return h
    }

    public func close(_ h: Int) { lock.lock(); docs[h] = nil; lock.unlock() }

    private func doc(_ h: Int) throws -> PDFDocument {
        lock.lock(); defer { lock.unlock() }
        guard let d = docs[h] else { throw PdfError.badHandle }
        return d
    }

    private func page(_ d: PDFDocument, _ i: Int) throws -> PDFPage {
        guard i >= 0, i < d.pageCount, let p = d.page(at: i) else { throw PdfError.badPage }
        return p
    }

    // MARK: info
    public func pageCount(_ h: Int) throws -> Int { opLock.lock(); defer { opLock.unlock() }; return try doc(h).pageCount }

    public func pageSize(_ h: Int, page i: Int) throws -> CGSize {
        opLock.lock(); defer { opLock.unlock() }
        let p = try page(try doc(h), i)
        let r = p.bounds(for: .cropBox)
        return p.rotation % 180 == 0 ? r.size : CGSize(width: r.height, height: r.width)
    }

    public func metadata(_ h: Int) throws -> [String: String] {
        opLock.lock(); defer { opLock.unlock() }
        let d = try doc(h)
        var out: [String: String] = [:]
        let a = d.documentAttributes ?? [:]
        let map: [(AnyHashable, String)] = [
            (PDFDocumentAttribute.titleAttribute, "title"), (PDFDocumentAttribute.authorAttribute, "author"),
            (PDFDocumentAttribute.subjectAttribute, "subject"), (PDFDocumentAttribute.creatorAttribute, "creator"),
            (PDFDocumentAttribute.producerAttribute, "producer"), (PDFDocumentAttribute.keywordsAttribute, "keywords"),
        ]
        for (k, name) in map {
            if let v = a[k] {
                if let s = v as? String { out[name] = s }
                else if let arr = v as? [String] { out[name] = arr.joined(separator: ", ") }
            }
        }
        for (k, name) in [(PDFDocumentAttribute.creationDateAttribute, "creationDate"),
                          (PDFDocumentAttribute.modificationDateAttribute, "modificationDate")] {
            if let dt = a[k] as? Date { out[name] = Self.isoFormatter.string(from: dt) }
        }
        out["version"] = "\(d.majorVersion).\(d.minorVersion)"
        out["encrypted"] = d.isEncrypted ? "true" : "false"
        return out
    }

    // MARK: outline
    public func outline(_ h: Int) throws -> [OutlineItem] {
        opLock.lock(); defer { opLock.unlock() }
        let d = try doc(h)
        guard let root = d.outlineRoot else { return [] }
        func walk(_ o: PDFOutline, _ depth: Int = 0) -> [OutlineItem] {
            if depth > 64 { return [] }
            return (0..<o.numberOfChildren).compactMap { idx in
                guard let c = o.child(at: idx) else { return nil }
                var pg: Int? = nil
                if let dest = c.destination, let p = dest.page { let ix = d.index(for: p); pg = ix == NSNotFound ? nil : ix }
                return OutlineItem(title: c.label ?? "", page: pg, children: walk(c, depth + 1))
            }
        }
        return walk(root)
    }

    // MARK: text
    public func text(_ h: Int, page i: Int? = nil) throws -> String {
        opLock.lock(); defer { opLock.unlock() }
        let d = try doc(h)
        if let i = i { return try page(d, i).string ?? "" }
        return d.string ?? ""
    }

    public func search(_ h: Int, query: String, caseInsensitive: Bool = true, limit: Int = 500) throws -> [SearchHit] {
        opLock.lock(); defer { opLock.unlock() }
        let d = try doc(h)
        guard !query.isEmpty, limit > 0 else { return [] }
        let opts: NSString.CompareOptions = caseInsensitive ? [.caseInsensitive] : []
        var hits: [SearchHit] = []
        for sel in d.findString(query, withOptions: opts) {
            for p in sel.pages {
                let idx = d.index(for: p)
                let rect = sel.bounds(for: p)
                let ctx = sel.copy() as? PDFSelection
                ctx?.extendForLineBoundaries()
                hits.append(SearchHit(page: idx, rect: rect, snippet: (ctx?.string ?? sel.string ?? "").trimmingCharacters(in: .whitespacesAndNewlines)))
                if hits.count >= limit { return hits }
            }
        }
        return hits
    }

    // MARK: forms
    public func formFields(_ h: Int) throws -> [FormField] {
        opLock.lock(); defer { opLock.unlock() }
        let d = try doc(h)
        var out: [FormField] = []
        for i in 0..<d.pageCount {
            guard let p = d.page(at: i) else { continue }
            for a in p.annotations where (a.type ?? "").hasSuffix("Widget") {
                let t: String
                switch a.widgetFieldType {
                case .text: t = "text"
                case .button: t = "button"
                case .choice: t = "choice"
                case .signature: t = "signature"
                default: t = "unknown"
                }
                out.append(FormField(page: i, name: a.fieldName ?? "", type: t, value: a.widgetStringValue))
            }
        }
        return out
    }

    // MARK: render
    /// Render a page to a bitmap. `width` is the output pixel width; height follows the aspect ratio.
    public func render(_ h: Int, page i: Int, width: Int) throws -> CGImage {
        opLock.lock(); defer { opLock.unlock() }
        let d = try doc(h)
        let p = try page(d, i)
        let box = p.bounds(for: .cropBox)
        let rot = p.rotation % 360
        let size = (rot % 180 == 0) ? box.size : CGSize(width: box.height, height: box.width)
        guard size.width > 0, size.height > 0, width > 0, width <= Self.maxRenderWidth else { throw PdfError.renderFailed }
        let scale = CGFloat(width) / size.width
        let hd = (size.height * scale).rounded()
        guard hd.isFinite, hd >= 0, hd * Double(width) <= Double(Self.maxRenderPixels) else { throw PdfError.renderFailed }
        let w = width, hgt = max(1, Int(hd))
        guard let ctx = CGContext(data: nil, width: w, height: hgt, bitsPerComponent: 8, bytesPerRow: 0,
                                  space: CGColorSpaceCreateDeviceRGB(),
                                  bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { throw PdfError.renderFailed }
        ctx.setFillColor(CGColor(red: 1, green: 1, blue: 1, alpha: 1))
        ctx.fill(CGRect(x: 0, y: 0, width: w, height: hgt))
        ctx.scaleBy(x: scale, y: scale)
        // Use CGPDFPage-style transform via PDFPage.draw (handles rotation and crop box).
        p.draw(with: .cropBox, to: ctx)
        guard let img = ctx.makeImage() else { throw PdfError.renderFailed }
        return img
    }

    /// Render and write PNG or JPEG. Returns the file URL path.
    @discardableResult
    public func renderToFile(_ h: Int, page i: Int, width: Int, format: String = "png",
                             quality: Double = 0.85, to path: String) throws -> String {
        let img = try render(h, page: i, width: width)
        let f = format.lowercased()
        guard ["png", "jpeg", "jpg"].contains(f) else { throw PdfError.badArgument }
        let jpeg = f != "png"
        let type = (jpeg ? "public.jpeg" : "public.png") as CFString
        guard let dest = CGImageDestinationCreateWithURL(URL(fileURLWithPath: path) as CFURL, type, 1, nil) else { throw PdfError.writeFailed }
        CGImageDestinationAddImage(dest, img, jpeg ? [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary : nil)
        guard CGImageDestinationFinalize(dest) else { throw PdfError.writeFailed }
        return path
    }

    // MARK: edit
    /// Set the absolute rotation (multiple of 90, any sign) of the given pages; writes a new file. Duplicate indices are harmless.
    public func rotate(_ h: Int, pages: [Int], degrees: Int, to path: String) throws {
        opLock.lock(); defer { opLock.unlock() }
        guard degrees % 90 == 0 else { throw PdfError.badArgument }
        let d = try doc(h)
        guard let copy = PDFDocument(data: d.dataRepresentation() ?? Data()) else { throw PdfError.writeFailed }
        for i in pages {
            let p = try page(copy, i)
            p.rotation = ((degrees % 360) + 360) % 360
        }
        guard copy.write(toFile: path) else { throw PdfError.writeFailed }
    }
}
