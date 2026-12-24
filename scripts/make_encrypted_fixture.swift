// macOS only: swift scripts/make_encrypted_fixture.swift out.pdf  (user+owner password "s3cret", 2 pages, "Secret page N")
import CoreGraphics
import CoreText
import Foundation
let out = CommandLine.arguments[1]
var box = CGRect(x: 0, y: 0, width: 200, height: 300)
let aux: [CFString: Any] = [kCGPDFContextUserPassword: "s3cret", kCGPDFContextOwnerPassword: "s3cret"]
let ctx = CGContext(URL(fileURLWithPath: out) as CFURL, mediaBox: &box, aux as CFDictionary)!
for k in 1...2 {
    ctx.beginPDFPage(nil)
    let line = CTLineCreateWithAttributedString(NSAttributedString(string: "Secret page \(k)", attributes: [NSAttributedString.Key(kCTFontAttributeName as String): CTFontCreateWithName("Helvetica" as CFString, 18, nil)]))
    ctx.textPosition = CGPoint(x: 20, y: 150); CTLineDraw(line, ctx); ctx.endPDFPage()
}
ctx.closePDF()
