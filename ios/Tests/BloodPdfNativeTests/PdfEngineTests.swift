import XCTest
import PDFKit
@testable import BloodPdfNative

final class PdfEngineTests: XCTestCase {
    var tmp: URL!
    let eng = PdfEngine()

    override func setUp() {
        tmp = FileManager.default.temporaryDirectory.appendingPathComponent("bpk-\(UUID().uuidString)")
        try? FileManager.default.createDirectory(at: tmp, withIntermediateDirectories: true)
    }
    override func tearDown() { try? FileManager.default.removeItem(at: tmp) }

    /// Build an N-page PDF with text "Page k hello" using CoreGraphics.
    func makePdf(pages n: Int, password: String? = nil, name: String = "t.pdf") -> String {
        let url = tmp.appendingPathComponent(name)
        var box = CGRect(x: 0, y: 0, width: 200, height: 300)
        var aux: [CFString: Any] = [kCGPDFContextTitle: "Fixture", kCGPDFContextAuthor: "bpk"]
        if let pw = password { aux[kCGPDFContextUserPassword] = pw; aux[kCGPDFContextOwnerPassword] = pw }
        let ctx = CGContext(url as CFURL, mediaBox: &box, aux as CFDictionary)!
        for k in 1...n {
            ctx.beginPDFPage(nil)
            let attr = NSAttributedString(string: "Page \(k) hello", attributes: [.font: CTFontCreateWithName("Helvetica" as CFString, 18, nil)])
            let line = CTLineCreateWithAttributedString(attr)
            ctx.textPosition = CGPoint(x: 20, y: 150)
            CTLineDraw(line, ctx)
            ctx.endPDFPage()
        }
        ctx.closePDF()
        return url.path
    }

    func testOpenAndCount() throws {
        let h = try eng.open(path: makePdf(pages: 3))
        XCTAssertEqual(try eng.pageCount(h), 3)
        let sz = try eng.pageSize(h, page: 0)
        XCTAssertEqual(sz.width, 200); XCTAssertEqual(sz.height, 300)
    }

    func testOpenData() throws {
        let data = try Data(contentsOf: URL(fileURLWithPath: makePdf(pages: 2)))
        XCTAssertEqual(try eng.pageCount(try eng.open(data: data)), 2)
        XCTAssertThrowsError(try eng.open(data: Data("junk".utf8))) { XCTAssertEqual($0 as? PdfError, .invalidPdf) }
        let enc = try Data(contentsOf: URL(fileURLWithPath: makePdf(pages: 1, password: "pw", name: "e.pdf")))
        XCTAssertThrowsError(try eng.open(data: enc)) { XCTAssertEqual($0 as? PdfError, .locked) }
        XCTAssertEqual(try eng.pageCount(try eng.open(data: enc, password: "pw")), 1)
    }

    func testConcurrentUse() throws {
        let h = try eng.open(path: makePdf(pages: 3))
        DispatchQueue.concurrentPerform(iterations: 40) { i in
            _ = try? eng.render(h, page: i % 3, width: 120)
            _ = try? eng.search(h, query: "hello")
            _ = try? eng.text(h, page: i % 3)
        }
        XCTAssertEqual(try eng.pageCount(h), 3)
    }

    func testOpenErrors() throws {
        XCTAssertThrowsError(try eng.open(path: "/nonexistent.pdf")) { XCTAssertEqual($0 as? PdfError, .notFound) }
        let bad = tmp.appendingPathComponent("bad.pdf"); try Data("nope".utf8).write(to: bad)
        XCTAssertThrowsError(try eng.open(path: bad.path)) { XCTAssertEqual($0 as? PdfError, .invalidPdf) }
        XCTAssertThrowsError(try eng.pageCount(999)) { XCTAssertEqual($0 as? PdfError, .badHandle) }
        let h = try eng.open(path: makePdf(pages: 1))
        XCTAssertThrowsError(try eng.text(h, page: 5)) { XCTAssertEqual($0 as? PdfError, .badPage) }
        eng.close(h)
        XCTAssertThrowsError(try eng.pageCount(h)) { XCTAssertEqual($0 as? PdfError, .badHandle) }
    }

    func testPassword() throws {
        let p = makePdf(pages: 2, password: "s3cret", name: "enc.pdf")
        XCTAssertThrowsError(try eng.open(path: p)) { XCTAssertEqual($0 as? PdfError, .locked) }
        XCTAssertThrowsError(try eng.open(path: p, password: "bad")) { XCTAssertEqual($0 as? PdfError, .wrongPassword) }
        let h = try eng.open(path: p, password: "s3cret")
        XCTAssertEqual(try eng.pageCount(h), 2)
        XCTAssertEqual(try eng.metadata(h)["encrypted"], "true")
    }

    func testMetadata() throws {
        let h = try eng.open(path: makePdf(pages: 1))
        let m = try eng.metadata(h)
        XCTAssertEqual(m["title"], "Fixture"); XCTAssertEqual(m["author"], "bpk")
    }

    func testTextAndSearch() throws {
        let h = try eng.open(path: makePdf(pages: 3))
        XCTAssertTrue(try eng.text(h, page: 1).contains("Page 2 hello"))
        XCTAssertTrue(try eng.text(h).contains("Page 3"))
        let hits = try eng.search(h, query: "page 2")
        XCTAssertEqual(hits.count, 1); XCTAssertEqual(hits[0].page, 1)
        XCTAssertGreaterThan(hits[0].rect.width, 0)
        XCTAssertEqual(try eng.search(h, query: "hello").count, 3)
        XCTAssertEqual(try eng.search(h, query: "PAGE", caseInsensitive: false).count, 0)
        XCTAssertEqual(try eng.search(h, query: "").count, 0)
        XCTAssertEqual(try eng.search(h, query: "hello", limit: 0).count, 0)
        XCTAssertEqual(try eng.search(h, query: "hello", limit: 2).count, 2)
    }

    func testRenderPngJpeg() throws {
        let h = try eng.open(path: makePdf(pages: 1))
        let img = try eng.render(h, page: 0, width: 100)
        XCTAssertEqual(img.width, 100); XCTAssertEqual(img.height, 150)
        let png = try eng.renderToFile(h, page: 0, width: 80, to: tmp.appendingPathComponent("a.png").path)
        let jpg = try eng.renderToFile(h, page: 0, width: 80, format: "jpeg", to: tmp.appendingPathComponent("a.jpg").path)
        let pd = try Data(contentsOf: URL(fileURLWithPath: png)); let jd = try Data(contentsOf: URL(fileURLWithPath: jpg))
        XCTAssertEqual(Array(pd.prefix(4)), [0x89, 0x50, 0x4E, 0x47])
        XCTAssertEqual(Array(jd.prefix(2)), [0xFF, 0xD8])
        XCTAssertThrowsError(try eng.render(h, page: 0, width: 0))
        XCTAssertThrowsError(try eng.render(h, page: 0, width: 1_000_000_000)) { XCTAssertEqual($0 as? PdfError, .renderFailed) }
        XCTAssertThrowsError(try eng.renderToFile(h, page: 0, width: 50, format: "webp", to: tmp.appendingPathComponent("x").path)) { XCTAssertEqual($0 as? PdfError, .badArgument) }
        XCTAssertThrowsError(try eng.renderToFile(h, page: 0, width: 50, to: "/nonexistent-dir/x.png")) { XCTAssertEqual($0 as? PdfError, .writeFailed) }
        // not blank: contains dark pixels
        let img2 = try eng.render(h, page: 0, width: 200)
        let data = img2.dataProvider!.data! as Data
        XCTAssertTrue(data.contains(where: { $0 < 100 }))
    }

    func testRotate() throws {
        let h = try eng.open(path: makePdf(pages: 2))
        let out = tmp.appendingPathComponent("r.pdf").path
        try eng.rotate(h, pages: [0], degrees: 90, to: out)
        let h2 = try eng.open(path: out)
        let s0 = try eng.pageSize(h2, page: 0), s1 = try eng.pageSize(h2, page: 1)
        XCTAssertEqual(s0.width, 300); XCTAssertEqual(s1.width, 200)
        XCTAssertThrowsError(try eng.rotate(h, pages: [0], degrees: 45, to: out)) { XCTAssertEqual($0 as? PdfError, .badArgument) }
        // absolute semantics: duplicates and pre-rotated pages
        try eng.rotate(h2, pages: [0, 0], degrees: 90, to: out)
        XCTAssertEqual(try eng.pageSize(try eng.open(path: out), page: 0).width, 300)
        try eng.rotate(h2, pages: [1], degrees: -90, to: out)
        XCTAssertEqual(try eng.pageSize(try eng.open(path: out), page: 1).width, 300)
        XCTAssertThrowsError(try eng.rotate(h, pages: [9], degrees: 90, to: out)) { XCTAssertEqual($0 as? PdfError, .badPage) }
        // rotated render swaps dimensions
        let img = try eng.render(h2, page: 0, width: 150)
        XCTAssertEqual(img.width, 150); XCTAssertEqual(img.height, 100)
    }

    func testOutlineAndForms() throws {
        let path = makePdf(pages: 2)
        let d = PDFDocument(url: URL(fileURLWithPath: path))!
        let root = PDFOutline(); let c = PDFOutline(); c.label = "Second"
        c.destination = PDFDestination(page: d.page(at: 1)!, at: .zero); root.insertChild(c, at: 0)
        d.outlineRoot = root
        let field = PDFAnnotation(bounds: CGRect(x: 10, y: 10, width: 100, height: 20), forType: .widget, withProperties: nil)
        field.widgetFieldType = .text; field.fieldName = "email"; field.widgetStringValue = "a@b.c"
        d.page(at: 0)!.addAnnotation(field)
        let link = PDFAnnotation(bounds: CGRect(x: 0, y: 0, width: 10, height: 10), forType: .link, withProperties: nil)
        d.page(at: 0)!.addAnnotation(link)
        let out = tmp.appendingPathComponent("f.pdf"); XCTAssertTrue(d.write(to: out))
        let h = try eng.open(path: out.path)
        let o = try eng.outline(h)
        XCTAssertEqual(o.first?.title, "Second"); XCTAssertEqual(o.first?.page, 1)
        let f = try eng.formFields(h)
        XCTAssertEqual(f.count, 1)
        XCTAssertEqual(f.first?.name, "email"); XCTAssertEqual(f.first?.type, "text"); XCTAssertEqual(f.first?.value, "a@b.c")
        XCTAssertEqual(try eng.outline(try eng.open(path: makePdf(pages: 1))).count, 0)
    }
}
