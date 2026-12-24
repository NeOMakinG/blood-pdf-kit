#if BLOOD_CORE
import Foundation
import CPdfk

public enum PdfCoreError: Error, Equatable { case code(Int64) }

/// Blood core operations (page count, select/split, merge, raw text). See docs/abi.md.
public enum PdfCore {
    public static var version: UInt64 { pdfk_version() }

    public static func pageCount(_ pdf: Data) throws -> Int {
        let r = pdf.withUnsafeBytes { pdfk_page_count($0.bindMemory(to: UInt8.self).baseAddress, $0.count) }
        if r < 0 { throw PdfCoreError.code(r) }
        return Int(r)
    }

    public static func checkSpec(_ spec: String, total: Int) throws -> Int {
        let bytes = Array(spec.utf8)
        let r = bytes.withUnsafeBufferPointer { pdfk_check_spec($0.baseAddress, $0.count, UInt64(total)) }
        if r < 0 { throw PdfCoreError.code(r) }
        return Int(r)
    }

    public static func select(_ pdf: Data, spec: String) throws -> Data {
        let s = Array(spec.utf8)
        return try call { out, cap in
            pdf.withUnsafeBytes { d in s.withUnsafeBufferPointer { sp in
                pdfk_select(d.bindMemory(to: UInt8.self).baseAddress, d.count, sp.baseAddress, sp.count, out, cap) } }
        }
    }

    public static func merge(_ pdfs: [Data]) throws -> Data {
        var frames = Data()
        for p in pdfs {
            guard p.count <= Int(UInt32.max) else { throw PdfCoreError.code(-17) }
            var n = UInt32(p.count).littleEndian
            withUnsafeBytes(of: &n) { frames.append(contentsOf: $0) }
            frames.append(p)
        }
        return try call { out, cap in
            frames.withUnsafeBytes { pdfk_merge($0.bindMemory(to: UInt8.self).baseAddress, $0.count, out, cap) }
        }
    }

    public static func text(_ pdf: Data) throws -> String {
        let d: Data = try call { out, cap in
            pdf.withUnsafeBytes { pdfk_text($0.bindMemory(to: UInt8.self).baseAddress, $0.count, out, cap) }
        }
        return String(data: d, encoding: .isoLatin1) ?? ""
    }

    /// Capacity-probe protocol: the call returns the full length; retry once with a larger buffer.
    private static func call(_ f: (UnsafeMutablePointer<UInt8>?, Int) -> Int64) throws -> Data {
        var cap = 1 << 16
        var buf = [UInt8](repeating: 0, count: cap)
        var n = buf.withUnsafeMutableBufferPointer { f($0.baseAddress, cap) }
        if n > Int64(cap) {
            cap = Int(n); buf = [UInt8](repeating: 0, count: cap)
            n = buf.withUnsafeMutableBufferPointer { f($0.baseAddress, cap) }
        }
        if n < 0 { throw PdfCoreError.code(n) }
        if blood_cdylib_last_trap() != 0 { throw PdfCoreError.code(-99) }
        guard n <= Int64(cap) else { throw PdfCoreError.code(-98) }
        return Data(buf.prefix(Int(n)))
    }
}
#endif
