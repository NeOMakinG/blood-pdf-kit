#if BLOOD_CORE
import XCTest
import CoreGraphics
import CoreText
@testable import BloodPdfNative

final class PdfCoreTests: XCTestCase {
    func pdf(_ n: Int) throws -> Data {
        // Build with CoreGraphics so no fixture files are needed.
        let data = NSMutableData()
        var box = CGRect(x: 0, y: 0, width: 200, height: 300)
        let ctx = CGContext(consumer: CGDataConsumer(data: data)!, mediaBox: &box, nil)!
        for k in 1...n {
            ctx.beginPDFPage(nil)
            let line = CTLineCreateWithAttributedString(NSAttributedString(string: "Page \(k) hello", attributes: [NSAttributedString.Key(kCTFontAttributeName as String): CTFontCreateWithName("Helvetica" as CFString, 18, nil)]))
            ctx.textPosition = CGPoint(x: 20, y: 150); CTLineDraw(line, ctx); ctx.endPDFPage()
        }
        ctx.closePDF()
        return data as Data
    }

    func testVersionCountSelectMerge() throws {
        XCTAssertEqual(PdfCore.version, 1)
        let five = try pdf(5), three = try pdf(3)
        XCTAssertEqual(try PdfCore.pageCount(five), 5)
        XCTAssertEqual(try PdfCore.checkSpec("2,4-5", total: 5), 3)
        XCTAssertEqual(try PdfCore.pageCount(try PdfCore.select(five, spec: "2,4-5")), 3)
        XCTAssertEqual(try PdfCore.pageCount(try PdfCore.merge([three, five])), 8)
        // output is readable by PDFKit
        let h = PdfEngine(); let id = try h.open(data: try PdfCore.select(five, spec: "1-2"))
        XCTAssertEqual(try h.pageCount(id), 2)
    }

    func testErrors() {
        XCTAssertThrowsError(try PdfCore.pageCount(Data("nope".utf8))) { XCTAssertEqual($0 as? PdfCoreError, .code(-1)) }
        XCTAssertThrowsError(try PdfCore.checkSpec("9", total: 5)) { XCTAssertEqual($0 as? PdfCoreError, .code(-14)) }
        XCTAssertThrowsError(try PdfCore.merge([]))
    }
}
#endif
