// PDFKit page extract / merge CLI (macOS). Usage: pdfkit_cli extract <in> <out> | merge <out> <in...>   Prints: ok <ms> <bytes> | err <msg>
import Foundation
import PDFKit
let a = CommandLine.arguments
func ms(_ t: DispatchTime) -> Double { Double(DispatchTime.now().uptimeNanoseconds - t.uptimeNanoseconds) / 1e6 }
let t0 = DispatchTime.now()
if a.count >= 4, a[1] == "extract" {
    guard let src = PDFDocument(url: URL(fileURLWithPath: a[2])) else { print("err open"); exit(1) }
    let dst = PDFDocument(); let k = max(1, (src.pageCount + 1) / 2)
    for i in 0..<k { if let p = src.page(at: i) { dst.insert(p, at: dst.pageCount) } }
    guard dst.write(to: URL(fileURLWithPath: a[3])) else { print("err write"); exit(1) }
    print("ok \(String(format: "%.3f", ms(t0))) \((try? FileManager.default.attributesOfItem(atPath: a[3])[.size] as? Int) ?? 0)")
} else if a.count >= 4, a[1] == "merge" {
    let dst = PDFDocument()
    for f in a[3...] { guard let s = PDFDocument(url: URL(fileURLWithPath: f)) else { print("err open"); exit(1) }; for i in 0..<s.pageCount { if let p = s.page(at: i) { dst.insert(p, at: dst.pageCount) } } }
    guard dst.write(to: URL(fileURLWithPath: a[2])) else { print("err write"); exit(1) }
    print("ok \(String(format: "%.3f", ms(t0))) \((try? FileManager.default.attributesOfItem(atPath: a[2])[.size] as? Int) ?? 0)")
} else { print("err usage"); exit(2) }
