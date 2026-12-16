# Erzeugt alle Logo-/Icon-Dateien: art\logo-launcher.webp (Launcher), art\logo.webp (Manager)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName PresentationCore, WindowsBase
Add-Type -ReferencedAssemblies PresentationCore, WindowsBase, System.Xaml -TypeDefinition @'
using System; using System.IO; using System.Collections.Generic;
using System.Windows; using System.Windows.Media; using System.Windows.Media.Imaging;
public static class LogoTool {
  static BitmapSource Load(string p) {
    var d = BitmapDecoder.Create(new Uri(p), BitmapCreateOptions.None, BitmapCacheOption.OnLoad);
    return new FormatConvertedBitmap(d.Frames[0], PixelFormats.Bgra32, null, 0);
  }
  // dunklen Hintergrund durchsichtig machen: Deckkraft = Helligkeit ueber der Grundfarbe
  static BitmapSource Cut(BitmapSource s) {
    int w = s.PixelWidth, h = s.PixelHeight; var p = new byte[w*h*4]; s.CopyPixels(p, w*4, 0);
    int bb = p[0], bg = p[1], br = p[2];
    for (int i = 0; i < p.Length; i += 4) {
      int b = Math.Max(0, p[i]-bb), g = Math.Max(0, p[i+1]-bg), r = Math.Max(0, p[i+2]-br);
      int m = Math.Max(b, Math.Max(g, r));
      if (m < 10) { p[i+3] = 0; continue; }
      p[i] = (byte)(b*255/m); p[i+1] = (byte)(g*255/m); p[i+2] = (byte)(r*255/m);
      p[i+3] = (byte)Math.Min(255, (m-9)*320/246);
    }
    return BitmapSource.Create(w, h, 96, 96, PixelFormats.Bgra32, null, p, w*4);
  }
  static BitmapSource Draw(BitmapSource s, int w, int h, Color? fill, double radius, Rect dst) {
    var v = new DrawingVisual(); RenderOptions.SetBitmapScalingMode(v, BitmapScalingMode.HighQuality);
    using (var c = v.RenderOpen()) {
      if (fill != null) {
        c.PushClip(new RectangleGeometry(new Rect(0, 0, w, h), radius, radius));
        c.DrawRectangle(new SolidColorBrush(fill.Value), null, new Rect(0, 0, w, h));
      }
      c.DrawImage(s, dst);
    }
    var t = new RenderTargetBitmap(w, h, 96, 96, PixelFormats.Pbgra32); t.Render(v);
    return new FormatConvertedBitmap(t, PixelFormats.Bgra32, null, 0);
  }
  static byte[] Png(BitmapSource s) {
    var e = new PngBitmapEncoder(); e.Frames.Add(BitmapFrame.Create(s));
    using (var m = new MemoryStream()) { e.Save(m); return m.ToArray(); }
  }
  static byte[] Dib(BitmapSource s) {
    int n = s.PixelWidth; var p = new byte[n*n*4]; s.CopyPixels(p, n*4, 0);
    var m = new MemoryStream(); var o = new BinaryWriter(m);
    o.Write(40); o.Write(n); o.Write(n*2); o.Write((short)1); o.Write((short)32);
    for (int i = 0; i < 6; i++) o.Write(0);
    for (int y = n-1; y >= 0; y--) o.Write(p, y*n*4, n*4);
    o.Write(new byte[((n+31)/32)*4*n]);
    return m.ToArray();
  }
  static void Ico(string file, BitmapSource src, Color fill) {
    int[] sizes = { 16, 24, 32, 48, 64, 128, 256 }; var data = new List<byte[]>();
    foreach (int n in sizes) {
      var img = Draw(src, n, n, fill, n*0.18, new Rect(0, 0, n, n));
      data.Add(n == 256 ? Png(img) : Dib(img));
    }
    using (var o = new BinaryWriter(File.Create(file))) {
      o.Write((short)0); o.Write((short)1); o.Write((short)sizes.Length);
      int off = 6 + 16*sizes.Length;
      for (int i = 0; i < sizes.Length; i++) {
        o.Write((byte)(sizes[i] % 256)); o.Write((byte)(sizes[i] % 256)); o.Write((short)0);
        o.Write((short)1); o.Write((short)32); o.Write(data[i].Length); o.Write(off); off += data[i].Length;
      }
      foreach (var d in data) o.Write(d);
    }
  }
  // Quadratischer Ausschnitt um das Sechseck: freigestellt, als Kachel und als TV-Banner
  static void Make(string file, out BitmapSource square, out Color fill, out byte[] logo, out byte[] icon, out byte[] banner) {
    var src = Load(file);
    var px = new byte[4]; src.CopyPixels(new Int32Rect(0, 0, 1, 1), px, 4, 0);
    fill = Color.FromRgb(px[2], px[1], px[0]);
    int side = 1130, x = 630 - side/2, y = 627 - side/2;
    square = new CroppedBitmap(src, new Int32Rect(x, y, side, side));
    var clear = new CroppedBitmap(Cut(src), new Int32Rect(x, y, side, side));
    logo = Png(Draw(clear, 512, 512, null, 0, new Rect(0, 0, 512, 512)));
    icon = Png(Draw(square, 512, 512, fill, 0, new Rect(0, 0, 512, 512)));
    banner = Png(Draw(square, 640, 360, fill, 0, new Rect(140, 0, 360, 360)));
  }
  static void Android(string res, byte[] logo, byte[] icon) {
    Directory.CreateDirectory(res + @"\drawable-nodpi");
    File.WriteAllBytes(res + @"\drawable-nodpi\ic_logo.png", logo);
    File.WriteAllBytes(res + @"\drawable-nodpi\ic_launcher.png", icon);
  }
  public static void Run(string root) {
    BitmapSource square; Color fill; byte[] logo, icon, banner;

    // Launcher: art\logo-launcher.webp
    Make(Path.Combine(root, @"art\logo-launcher.webp"), out square, out fill, out logo, out icon, out banner);
    var lres = Path.Combine(root, @"launcher-android\app\src\main\res");
    Android(lres, logo, icon);
    Directory.CreateDirectory(lres + @"\drawable-xhdpi");
    File.WriteAllBytes(lres + @"\drawable-xhdpi\banner.png", banner);

    // Manager (Android und Windows): art\logo.webp
    Make(Path.Combine(root, @"art\logo.webp"), out square, out fill, out logo, out icon, out banner);
    Android(Path.Combine(root, @"manager-android\app\src\main\res"), logo, icon);
    File.WriteAllBytes(Path.Combine(root, @"windows\logo.png"), logo);
    Ico(Path.Combine(root, @"windows\app.ico"), square, fill);
  }
}
'@
[LogoTool]::Run((Split-Path $PSScriptRoot))
