import AppKit
let out = CommandLine.arguments[1]
func draw(_ px: Int) -> Data {
    let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: px, pixelsHigh: px, bitsPerSample: 8, samplesPerPixel: 4,
        hasAlpha: true, isPlanar: false, colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
    let s = CGFloat(px) / 1024
    func box(_ x: CGFloat, _ y: CGFloat, _ w: CGFloat, _ h: CGFloat, _ r: CGFloat, _ c: UInt32) {
        NSColor(red: CGFloat(c >> 16 & 255) / 255, green: CGFloat(c >> 8 & 255) / 255, blue: CGFloat(c & 255) / 255, alpha: 1).setFill()
        NSBezierPath(roundedRect: NSRect(x: x * s, y: y * s, width: w * s, height: h * s), xRadius: r * s, yRadius: r * s).fill()
    }
    box(100, 100, 824, 824, 185, 0x0b6b63)
    box(212, 302, 600, 420, 48, 0xffffff)
    box(272, 500, 130, 110, 22, 0xe0a63a)
    box(272, 420, 250, 30, 15, 0x9db8b4)
    box(272, 364, 180, 30, 15, 0xdde5e3)
    let tick = NSBezierPath()
    tick.move(to: NSPoint(x: 560 * s, y: 460 * s)); tick.line(to: NSPoint(x: 630 * s, y: 390 * s)); tick.line(to: NSPoint(x: 750 * s, y: 550 * s))
    tick.lineWidth = 48 * s; tick.lineCapStyle = .round; tick.lineJoinStyle = .round
    NSColor(red: 0.043, green: 0.42, blue: 0.388, alpha: 1).setStroke(); tick.stroke()
    return rep.representation(using: .png, properties: [:])!
}
for (n, px) in [("16x16", 16), ("16x16@2x", 32), ("32x32", 32), ("32x32@2x", 64), ("128x128", 128), ("128x128@2x", 256),
                ("256x256", 256), ("256x256@2x", 512), ("512x512", 512), ("512x512@2x", 1024)] {
    try! draw(px).write(to: URL(fileURLWithPath: "\(out)/icon_\(n).png"))
}
