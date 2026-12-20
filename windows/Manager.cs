// C# 5 kompatibel (Windows-eigener csc.exe).
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.IO;
using System.IO.Compression;
using System.Net;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace DennLauncher
{
    static class Program
    {
        [STAThread]
        static void Main()
        {
            Application.EnableVisualStyles();
            Application.Run(new MainForm());
        }
    }

    class MainForm : Form
    {
        const string Pkg = "de.denn.launcher";
        static readonly string[] Stock = { "com.amazon.tv.launcher", "com.amazon.firelauncher" };
        const string PlatformToolsUrl = "https://dl.google.com/android/repository/platform-tools-latest-windows.zip";

        static readonly Color Bg = ColorTranslator.FromHtml("#07080F");
        static readonly Color Card = ColorTranslator.FromHtml("#151A2B");
        static readonly Color Accent = ColorTranslator.FromHtml("#22D3EE");
        static readonly Color Dim = ColorTranslator.FromHtml("#9AA5C4");

        readonly string baseDir = AppDomain.CurrentDomain.BaseDirectory;
        readonly string dataDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "DennLauncherManager");
        string adbPath { get { return Path.Combine(baseDir, "platform-tools", "adb.exe"); } }

        TextBox ipBox, logBox;
        Label statusLabel;
        ListBox appList;
        readonly List<Button> actionButtons = new List<Button>();

        public MainForm()
        {
            Text = "Denn's Launcher Manager - Fire TV";
            ClientSize = new Size(860, 736);
            StartPosition = FormStartPosition.CenterScreen;
            BackColor = Bg; ForeColor = Color.White;
            Font = new Font("Segoe UI", 10f);
            FormBorderStyle = FormBorderStyle.FixedSingle; MaximizeBox = false;
            Directory.CreateDirectory(dataDir);
            BuildUi();
            ipBox.Text = ReadSetting("ip", "192.168.");
            Shown += delegate { SelfUpdate.Check(this, dataDir, false, Log); };
        }

        // ------------------------------------------------------------ UI

        void BuildUi()
        {
            Label title = new Label { Text = "Denn's Launcher Manager", Font = new Font("Segoe UI", 18f, FontStyle.Bold), Location = new Point(72, 14), AutoSize = true };
            Controls.Add(title);
            using (Stream logo = System.Reflection.Assembly.GetExecutingAssembly().GetManifestResourceStream("logo.png"))
                Controls.Add(new PictureBox { Image = Image.FromStream(logo), SizeMode = PictureBoxSizeMode.Zoom, Location = new Point(14, 4), Size = new Size(52, 52) });
            Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);

            Controls.Add(new Label { Text = "Fire TV IP-Adresse:", Location = new Point(22, 62), AutoSize = true, ForeColor = Dim });
            ipBox = new TextBox { Location = new Point(165, 58), Width = 160, BackColor = Card, ForeColor = Color.White, BorderStyle = BorderStyle.FixedSingle };
            Controls.Add(ipBox);
            Button connect = MakeButton("Verbinden", 335, 56, 120, delegate { Do("Verbinden", Connect); }, true);
            statusLabel = new Label { Location = new Point(470, 62), Size = new Size(380, 22), ForeColor = Dim, Text = "Nicht verbunden" };
            Controls.Add(statusLabel);
            Controls.Add(new Label { Text = "Am Fire TV: Einstellungen > Mein Fire TV > Entwickleroptionen > ADB-Debugging einschalten.", Location = new Point(22, 100), AutoSize = true, ForeColor = Dim, Font = new Font("Segoe UI", 8.5f) });

            // Linke Spalte: Launcher
            Controls.Add(Header("Launcher", 22, 125));
            int y = 155;
            MakeButton("Launcher installieren / aktualisieren", 22, y, 340, delegate { Do("Launcher installieren", InstallLauncher); }, true); y += 46;
            MakeButton("Launcher aktivieren (Standard-Home)", 22, y, 340, delegate { Do("Launcher aktivieren", ActivateLauncher); }, false); y += 46;
            MakeButton("Launcher deaktivieren (Amazon-Home zurück)", 22, y, 340, delegate { Do("Launcher deaktivieren", DeactivateLauncher); }, false); y += 46;
            MakeButton("Design && Effekte ...", 22, y, 167, delegate { OpenStyle(); }, false);
            MakeButton("Eigenes Bild ...", 195, y, 167, delegate { ChooseBackground(); }, false); y += 46;
            MakeButton("Launcher komplett entfernen", 22, y, 340, delegate { RemoveAll(); }, false); y += 56;

            Controls.Add(Header("Denn's Apps", 22, y)); y += 30;
            MakeButton("Denn's IPTV APP installieren / aktualisieren", 22, y, 340, delegate { InstallIptv(); }, true); y += 46;
            MakeButton("Denn's Downloader installieren / aktualisieren", 22, y, 340, delegate { InstallDownloader(); }, true);

            // Rechte Spalte: Apps
            Controls.Add(Header("Apps auf dem Fire TV", 400, 125));
            MakeButton("Live-Ansicht: Apps verschieben und ausblenden", 400, 155, 440, delegate { OpenLive(); }, true);
            appList = new ListBox { Location = new Point(400, 201), Size = new Size(440, 164), BackColor = Card, ForeColor = Color.White, BorderStyle = BorderStyle.None };
            Controls.Add(appList);
            MakeButton("App von URL installieren ...", 400, 418, 440, delegate { InstallUrlDialog(); }, false);
            MakeButton("Liste aktualisieren", 400, 372, 140, delegate { Do("Apps laden", LoadApps); }, false);
            MakeButton("APK installieren ...", 548, 372, 140, delegate { InstallApkDialog(); }, false);
            MakeButton("Deinstallieren", 696, 372, 144, delegate { UninstallSelected(); }, false);

            MakeButton("Nach Updates suchen", 656, 14, 184, delegate { SelfUpdate.Check(this, dataDir, true, Log); }, false);

            logBox = new TextBox { Location = new Point(22, 536), Size = new Size(818, 180), Multiline = true, ReadOnly = true, ScrollBars = ScrollBars.Vertical, BackColor = Color.Black, ForeColor = Color.LightGray, Font = new Font("Consolas", 9f), BorderStyle = BorderStyle.None };
            Controls.Add(logBox);
        }

        Label Header(string text, int x, int y)
        {
            return new Label { Text = text, Location = new Point(x, y), AutoSize = true, Font = new Font("Segoe UI", 11f, FontStyle.Bold), ForeColor = Accent };
        }

        Button MakeButton(string text, int x, int y, int w, EventHandler click, bool primary)
        {
            Button b = new Button { Text = text, Location = new Point(x, y), Size = new Size(w, 38), FlatStyle = FlatStyle.Flat, BackColor = primary ? Accent : Card, ForeColor = primary ? Color.Black : Color.White, Cursor = Cursors.Hand };
            b.FlatAppearance.BorderSize = 0;
            if (primary)
            {
                b.ForeColor = Color.White;
                b.Font = new Font("Segoe UI", 10f, FontStyle.Bold);
                b.Paint += delegate(object s, PaintEventArgs pe)
                {
                    Button bt = (Button)s;
                    using (LinearGradientBrush br = new LinearGradientBrush(bt.ClientRectangle, ColorTranslator.FromHtml("#22D3EE"), ColorTranslator.FromHtml("#EC4899"), 0f))
                    {
                        ColorBlend cb = new ColorBlend(3);
                        cb.Colors = new Color[] { ColorTranslator.FromHtml("#22D3EE"), ColorTranslator.FromHtml("#8B5CF6"), ColorTranslator.FromHtml("#EC4899") };
                        cb.Positions = new float[] { 0f, 0.5f, 1f };
                        br.InterpolationColors = cb;
                        pe.Graphics.FillRectangle(br, bt.ClientRectangle);
                    }
                    TextRenderer.DrawText(pe.Graphics, bt.Text, bt.Font, bt.ClientRectangle, bt.Enabled ? ColorTranslator.FromHtml("#07080F") : Color.Gray,
                        TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
                };
            }
            b.Click += click;
            Controls.Add(b);
            actionButtons.Add(b);
            return b;
        }

        // ------------------------------------------------------------ Helfer

        void Log(string s)
        {
            if (InvokeRequired) { BeginInvoke(new Action<string>(Log), s); return; }
            logBox.AppendText(s + Environment.NewLine);
        }

        void SetStatus(string s)
        {
            if (InvokeRequired) { BeginInvoke(new Action<string>(SetStatus), s); return; }
            statusLabel.Text = s;
        }

        string ReadSetting(string key, string def)
        {
            try { string f = Path.Combine(dataDir, key + ".txt"); return File.Exists(f) ? File.ReadAllText(f).Trim() : def; } catch { return def; }
        }
        void WriteSetting(string key, string val)
        {
            try { File.WriteAllText(Path.Combine(dataDir, key + ".txt"), val); } catch { }
        }

        string Target { get { string t = ipBox.Text.Trim(); return t.Contains(":") ? t : t + ":5555"; } }

        string Adb(string args, out int code)
        {
            ProcessStartInfo psi = new ProcessStartInfo(adbPath, args);
            psi.UseShellExecute = false; psi.CreateNoWindow = true;
            psi.RedirectStandardOutput = true; psi.RedirectStandardError = true;
            psi.StandardOutputEncoding = Encoding.UTF8;
            using (Process p = Process.Start(psi))
            {
                string o = p.StandardOutput.ReadToEnd();
                string e = p.StandardError.ReadToEnd();
                p.WaitForExit();
                code = p.ExitCode;
                return (o + e).Trim();
            }
        }

        string Dev(string args) { int c; return Adb("-s " + Target + " " + args, out c); }
        string DevCode(string args, out int c) { return Adb("-s " + Target + " " + args, out c); }
        string Shell(string cmd) { string r = Dev("shell " + cmd); return r; }

        bool EnsureAdb()
        {
            if (File.Exists(adbPath)) return true;
            bool ok = false;
            Invoke(new Action(delegate
            {
                ok = MessageBox.Show(this, "ADB (Android Platform-Tools von Google, ca. 7 MB) wurde nicht gefunden.\nJetzt von dl.google.com herunterladen?",
                    "ADB fehlt", MessageBoxButtons.YesNo, MessageBoxIcon.Question) == DialogResult.Yes;
            }));
            if (!ok) return false;
            Log("Lade Platform-Tools ...");
            string zip = Path.Combine(Path.GetTempPath(), "platform-tools.zip");
            ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072;
            using (WebClient wc = new WebClient()) { wc.DownloadFile(PlatformToolsUrl, zip); }
            ZipFile.ExtractToDirectory(zip, baseDir);
            File.Delete(zip);
            return File.Exists(adbPath);
        }

        void Do(string name, Action work)
        {
            SetBusy(true);
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    Log("> " + name);
                    if (!EnsureAdb()) { Log("Abgebrochen: ADB nicht verfügbar."); return; }
                    work();
                }
                catch (Exception ex) { Log("FEHLER: " + ex.Message); }
                finally { SetBusy(false); }
            });
        }

        void SetBusy(bool busy)
        {
            if (InvokeRequired) { BeginInvoke(new Action<bool>(SetBusy), busy); return; }
            foreach (Button b in actionButtons) b.Enabled = !busy;
            UseWaitCursor = busy;
        }

        bool Ready()
        {
            string st = Dev("get-state");
            if (st.Contains("device")) return true;
            Log("Fire TV nicht verbunden. Erst 'Verbinden' klicken.");
            return false;
        }

        List<string> InstalledStock()
        {
            string all = Shell("pm list packages");
            List<string> l = new List<string>();
            foreach (string s in Stock) if (all.Contains("package:" + s)) l.Add(s);
            return l;
        }

        // ------------------------------------------------------------ Aktionen

        void Connect()
        {
            WriteSetting("ip", ipBox.Text.Trim());
            int c; string r = Adb("connect " + Target, out c);
            Log(r);
            string st = Dev("get-state");
            if (st.Contains("device"))
            {
                string model = Shell("getprop ro.product.model");
                SetStatus("Verbunden: " + model);
                RefreshState();
                LoadApps();
            }
            else SetStatus("Nicht verbunden (am TV ADB-Debugging erlauben?)");
        }

        void RefreshState()
        {
            string pk = Shell("pm list packages " + Pkg);
            bool installed = pk.Contains("package:" + Pkg);
            string dis = Shell("pm list packages -d");
            bool active = RedirectEnabled();
            foreach (string s in Stock) if (dis.Contains("package:" + s)) active = true;
            Log("Status: Launcher " + (installed ? "installiert" : "nicht installiert") + ", " + (active ? "AKTIV" : "nicht aktiv"));
        }

        const string Svc = Pkg + "/" + Pkg + ".HomeRedirectService";

        static string FirstLine(string r) { int i = r.IndexOf('\n'); return i > 0 ? r.Substring(0, i).Trim() : r; }

        static bool Failed(string r) { return r.Contains("Exception") || r.Contains("Error") || r.Contains("denied") || r.Contains("Denial") || r.Contains("not found") || r.Contains("Unknown") || r.Contains("inaccessible"); }

        string Services()
        {
            string c = Shell("settings get secure enabled_accessibility_services").Trim();
            return (c == "null") ? "" : c;
        }

        static bool IsOurs(string s) { return s.StartsWith(Pkg + "/") && s.Contains("HomeRedirectService"); }

        bool RedirectEnabled() { foreach (string s in Services().Split(':')) if (IsOurs(s)) return true; return false; }

        void EnableRedirect()
        {
            string cur = Services();
            if (!RedirectEnabled()) cur = cur.Length == 0 ? Svc : cur + ":" + Svc;
            Log(Shell("settings put secure enabled_accessibility_services " + cur));
            Log(Shell("settings put secure accessibility_enabled 1"));
            // damit der Launcher die Weiterleitung nach seinen Updates selbst wieder einschalten kann
            Shell("pm grant " + Pkg + " android.permission.WRITE_SECURE_SETTINGS");
        }

        void DisableRedirect()
        {
            Shell("pm revoke " + Pkg + " android.permission.WRITE_SECURE_SETTINGS");
            List<string> keep = new List<string>();
            foreach (string s in Services().Split(':')) if (s.Length > 0 && !IsOurs(s)) keep.Add(s);
            if (keep.Count == 0) Shell("settings delete secure enabled_accessibility_services");
            else Shell("settings put secure enabled_accessibility_services " + string.Join(":", keep.ToArray()));
        }

        void EnableStockIfDisabled()
        {
            string dis = Shell("pm list packages -d");
            foreach (string s in InstalledStock())
                if (dis.Contains("package:" + s)) Log("Aktiviere " + s + ": " + Shell("pm enable " + s));
        }

        void InstallLauncher()
        {
            if (!Ready()) return;
            string apk = Path.Combine(baseDir, "launcher.apk");
            if (!File.Exists(apk)) { Log("launcher.apk fehlt neben dem Programm."); return; }
            bool hadRedirect = RedirectEnabled();
            Log("Installiere Launcher ...");
            string res = Dev("install -r \"" + apk + "\"");
            Log(res);
            if (res.Contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE") || res.Contains("signatures do not match"))
            {
                // Ältere Version war mit einem anderen Schlüssel signiert -> einmalig deinstallieren und neu installieren
                Log("Andere Signatur erkannt - deinstalliere die alte Version und installiere neu (Launcher-Einstellungen werden dabei zurückgesetzt).");
                Log(Dev("uninstall " + Pkg));
                res = Dev("install \"" + apk + "\"");
                Log(res);
            }
            if (hadRedirect)
            {
                // Beim Aktualisieren löscht Android die Bedienungshilfe-Einstellung -> neu einschalten
                Shell("am start -n " + Pkg + "/.MainActivity");
                Thread.Sleep(2000);
                EnableRedirect();
                Log(RedirectEnabled() ? "Weiterleitung wieder eingeschaltet." : "Weiterleitung bitte erneut mit 'Launcher aktivieren' einschalten.");
            }
            RefreshState();
        }

        void ActivateLauncher()
        {
            if (!Ready()) return;
            // Weg 1: Amazon-Launcher abschalten (geht nur auf älterem Fire OS)
            foreach (string s in InstalledStock())
                Log("Deaktiviere " + s + ": " + FirstLine(Shell("pm disable-user --user 0 " + s)));
            string dis = Shell("pm list packages -d");
            bool stockOff = false;
            foreach (string s in Stock) if (dis.Contains("package:" + s)) stockOff = true;
            // Weg 2: Weiterleitung per Bedienungshilfe-Dienst (funktioniert ohne Sonderrechte)
            if (!stockOff)
            {
                Log("Amazon-Launcher ist geschützt - nutze Home-Weiterleitung per Bedienungshilfe.");
                EnableRedirect();
                if (RedirectEnabled()) Log("Weiterleitung ist eingeschaltet. Jetzt Home-Taste drücken.");
                else Log("FEHLER: Weiterleitung konnte nicht eingeschaltet werden. Bitte am TV unter Einstellungen > Barrierefreiheit den Dienst 'Denn's Launcher' manuell aktivieren.");
            }
            Shell("input keyevent KEYCODE_HOME");
            Log("Fertig. Mit 'Launcher deaktivieren' wird alles zurückgesetzt.");
            RefreshState();
        }

        void DeactivateLauncher()
        {
            if (!Ready()) return;
            DisableRedirect();
            EnableStockIfDisabled();
            Shell("input keyevent KEYCODE_HOME");
            RefreshState();
        }

        void RemoveAll()
        {
            if (MessageBox.Show(this, "Launcher vom Fire TV komplett entfernen?\nDer Amazon-Launcher wird wieder aktiviert, Einstellungen und Hintergrund des Launchers werden gelöscht.",
                "Komplett entfernen", MessageBoxButtons.YesNo, MessageBoxIcon.Warning) != DialogResult.Yes) return;
            Do("Launcher entfernen", delegate
            {
                if (!Ready()) return;
                DisableRedirect();
                EnableStockIfDisabled();
                Log("Deinstalliere: " + Dev("uninstall " + Pkg));
                Shell("input keyevent KEYCODE_HOME");
                RefreshState();
            });
        }

        void ChooseBackground()
        {
            using (OpenFileDialog dlg = new OpenFileDialog())
            {
                dlg.Filter = "Bilder|*.jpg;*.jpeg;*.png;*.bmp";
                if (dlg.ShowDialog(this) != DialogResult.OK) return;
                string src = dlg.FileName;
                Do("Hintergrund senden", delegate
                {
                    if (!Ready()) return;
                    string tmp = Path.Combine(Path.GetTempPath(), "denn_bg.jpg");
                    using (Image img = Image.FromFile(src))
                    using (Bitmap bmp = new Bitmap(1920, 1080))
                    using (Graphics g = Graphics.FromImage(bmp))
                    {
                        g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                        float s = Math.Max(1920f / img.Width, 1080f / img.Height);
                        float w = img.Width * s, h = img.Height * s;
                        g.DrawImage(img, (1920 - w) / 2, (1080 - h) / 2, w, h);
                        ImageCodecInfo jpg = null;
                        foreach (ImageCodecInfo c in ImageCodecInfo.GetImageEncoders()) if (c.MimeType == "image/jpeg") jpg = c;
                        EncoderParameters ep = new EncoderParameters(1);
                        ep.Param[0] = new EncoderParameter(System.Drawing.Imaging.Encoder.Quality, 88L);
                        bmp.Save(tmp, jpg, ep);
                    }
                    string dir = "/sdcard/Android/data/" + Pkg + "/files";
                    Shell("mkdir -p " + dir);
                    Log(Dev("push \"" + tmp + "\" " + dir + "/background.jpg"));
                    Shell("touch " + dir + "/background.jpg");
                    Log("Hintergrund gesendet. Er wird beim nächsten Öffnen des Launchers übernommen.");
                });
            }
        }

        // ---- Denn's IPTV APP: immer das aktuelle Release von GitHub (Cooper81/Denn-s-IPTV)
        const string IptvRepo = "Cooper81/Denn-s-IPTV";
        const string IptvPkg = "io.github.cooper81.denns_iptv";

        void InstallIptv()
        {
            InstallRelease("Denn's IPTV", IptvRepo, IptvPkg, "iptv");
        }

        void InstallDownloader()
        {
            InstallRelease("Denn's Downloader", "Cooper81/Denn-s-Downloader", "de.cooper81.denns_downloader", "downloader");
        }

        // Neuestes GitHub-Release einer App holen und auf dem Fire TV installieren.
        void InstallRelease(string appName, string repo, string pkg, string key)
        {
            Do(appName + " installieren (aktuelle Version)", delegate
            {
                if (!Ready()) return;
                string apk = null;
                try { apk = DownloadLatest(repo, key); }
                catch (Exception ex)
                {
                    Log("GitHub nicht erreichbar: " + ex.Message);
                    string local = Path.Combine(baseDir, key + ".apk");
                    if (File.Exists(local)) { Log("Nutze mitgelieferte " + key + ".apk (evtl. nicht aktuell)."); apk = local; }
                }
                if (apk == null) { Log("Keine APK verfügbar - Installation abgebrochen."); return; }
                string before = InstalledVersion(pkg);
                Log("Installiere " + Path.GetFileName(apk) + " ...");
                string res = Dev("install -r \"" + apk + "\"");
                Log(res);
                string after = InstalledVersion(pkg);
                if (res.Contains("INSTALL_FAILED_OLDER_SDK"))
                    Log("FEHLER: Diese Version von " + appName + " braucht eine neuere Android-Version, als dieses Fire TV hat (Android " + Shell("getprop ro.build.version.release").Trim() + "). Installation nicht möglich.");
                else if (!res.Contains("Success") || after.Length == 0)
                    Log("FEHLER: Installation fehlgeschlagen (siehe oben).");
                else
                    Log(appName + ": " + (before.Length == 0 ? "neu installiert" : "vorher " + before) + " -> jetzt " + after);
                LoadApps();
            });
        }

        string InstalledVersion(string pkg)
        {
            string r = Shell("dumpsys package " + pkg);
            foreach (string line in r.Split('\n'))
            {
                string t = line.Trim();
                if (t.StartsWith("versionName=")) return t.Substring(12);
            }
            return "";
        }

        // Lädt die zur CPU des Fire TV passende APK des neuesten GitHub-Releases und prüft die SHA-256-Summe.
        string DownloadLatest(string repo, string key)
        {
            ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072;
            string abis = Shell("getprop ro.product.cpu.abilist");
            string abi = abis.Contains("arm64-v8a") ? "arm64-v8a" : "armeabi-v7a";
            Log("CPU-Architektur des Fire TV: " + abi);

            string json;
            using (WebClient wc = new WebClient())
            {
                wc.Headers[HttpRequestHeader.UserAgent] = "DennLauncherManager";
                json = wc.DownloadString("https://api.github.com/repos/" + repo + "/releases/latest");
            }
            System.Web.Script.Serialization.JavaScriptSerializer js = new System.Web.Script.Serialization.JavaScriptSerializer();
            js.MaxJsonLength = int.MaxValue;
            Dictionary<string, object> rel = js.Deserialize<Dictionary<string, object>>(json);
            string tag = (string)rel["tag_name"];
            Log("Neuestes Release: " + tag);

            string url = null, name = null, sumsUrl = null;
            foreach (object o in (System.Collections.IEnumerable)rel["assets"])
            {
                Dictionary<string, object> asset = (Dictionary<string, object>)o;
                string n = (string)asset["name"];
                string u = (string)asset["browser_download_url"];
                if (n.EndsWith(".apk") && n.Contains(abi)) { name = n; url = u; }
                if (n == "SHA256SUMS.txt") sumsUrl = u;
            }
            if (url == null) throw new Exception("Keine APK für " + abi + " im Release " + tag);

            string cacheDir = Path.Combine(dataDir, key);
            Directory.CreateDirectory(cacheDir);
            string file = Path.Combine(cacheDir, name);
            string expected = null;
            if (sumsUrl != null)
            {
                using (WebClient wc = new WebClient())
                {
                    wc.Headers[HttpRequestHeader.UserAgent] = "DennLauncherManager";
                    foreach (string line in wc.DownloadString(sumsUrl).Split('\n'))
                    {
                        string[] parts = line.Trim().Split(new char[] { ' ', '*' }, StringSplitOptions.RemoveEmptyEntries);
                        if (parts.Length >= 2 && parts[parts.Length - 1] == name) expected = parts[0].ToLower();
                    }
                }
            }
            if (!(File.Exists(file) && (expected == null || Sha256(file) == expected)))
            {
                Log("Lade " + name + " ...");
                using (WebClient wc = new WebClient())
                {
                    wc.Headers[HttpRequestHeader.UserAgent] = "DennLauncherManager";
                    wc.DownloadFile(url, file);
                }
            }
            if (expected != null)
            {
                if (Sha256(file) != expected) { File.Delete(file); throw new Exception("Prüfsumme stimmt nicht - Download verworfen."); }
                Log("Prüfsumme (SHA-256) stimmt.");
            }
            foreach (string old in Directory.GetFiles(cacheDir, "*.apk")) if (old != file) { try { File.Delete(old); } catch { } }
            return file;
        }

        static string Sha256(string path)
        {
            using (System.Security.Cryptography.SHA256 sha = System.Security.Cryptography.SHA256.Create())
            using (FileStream fs = File.OpenRead(path))
            {
                StringBuilder sb = new StringBuilder();
                foreach (byte b in sha.ComputeHash(fs)) sb.Append(b.ToString("x2"));
                return sb.ToString();
            }
        }

        void InstallUrlDialog()
        {
            using (Form f = new Form())
            {
                f.Text = "App von URL installieren";
                f.ClientSize = new Size(560, 130);
                f.StartPosition = FormStartPosition.CenterParent;
                f.FormBorderStyle = FormBorderStyle.FixedDialog; f.MaximizeBox = false; f.MinimizeBox = false;
                f.BackColor = Bg; f.ForeColor = Color.White; f.Font = Font;
                f.Controls.Add(new Label { Text = "Adresse der APK (https):", Location = new Point(14, 14), AutoSize = true });
                TextBox box = new TextBox { Location = new Point(16, 42), Width = 528, BackColor = Card, ForeColor = Color.White, BorderStyle = BorderStyle.FixedSingle, Text = ReadSetting("url", "") };
                Button ok = new Button { Text = "Installieren", Location = new Point(304, 82), Size = new Size(116, 34), DialogResult = DialogResult.OK, FlatStyle = FlatStyle.Flat, BackColor = Card };
                Button cancel = new Button { Text = "Abbrechen", Location = new Point(428, 82), Size = new Size(116, 34), DialogResult = DialogResult.Cancel, FlatStyle = FlatStyle.Flat, BackColor = Card };
                f.Controls.Add(box); f.Controls.Add(ok); f.Controls.Add(cancel);
                f.AcceptButton = ok; f.CancelButton = cancel;
                if (f.ShowDialog(this) != DialogResult.OK) return;
                string url = box.Text.Trim();
                if (url.Length == 0) return;
                WriteSetting("url", url);
                Do("Von URL installieren", delegate
                {
                    if (!Ready()) return;
                    string apk = DownloadApk(url);
                    Log(Dev("install -r \"" + apk + "\""));
                    File.Delete(apk);
                    LoadApps();
                });
            }
        }

        // Nur https; die Datei muss eine APK sein (ZIP-Archiv, beginnt mit "PK").
        string DownloadApk(string url)
        {
            if (url.StartsWith("http://", StringComparison.OrdinalIgnoreCase)) throw new Exception("Nur https-Adressen sind erlaubt (http ist unverschlüsselt).");
            if (!url.StartsWith("https://", StringComparison.OrdinalIgnoreCase)) url = "https://" + url;
            ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072;
            Log("Lade " + url);
            string file = Path.Combine(Path.GetTempPath(), "denn_url.apk");
            using (WebClient wc = new WebClient())
            {
                wc.Headers[HttpRequestHeader.UserAgent] = "DennLauncherManager";
                wc.DownloadFile(url, file);
            }
            using (FileStream fs = File.OpenRead(file))
            {
                if (fs.ReadByte() != 'P' || fs.ReadByte() != 'K') throw new Exception("Das ist keine APK. Die Adresse muss direkt auf die Datei zeigen.");
            }
            Log((new FileInfo(file).Length / 1024) + " KB geladen, installiere ...");
            return file;
        }

        void InstallApkDialog()
        {
            using (OpenFileDialog dlg = new OpenFileDialog())
            {
                dlg.Filter = "Android-App|*.apk";
                if (dlg.ShowDialog(this) != DialogResult.OK) return;
                string a = dlg.FileName;
                Do("APK installieren", delegate
                {
                    if (!Ready()) return;
                    Log(Dev("install -r \"" + a + "\""));
                    LoadApps();
                });
            }
        }

        void OpenStyle()
        {
            if (ipBox.Text.Trim().Length < 7) { Log("Erst die IP-Adresse eintragen und 'Verbinden' klicken."); return; }
            new StyleForm(Shell).Show(this);
        }

        void OpenLive()
        {
            if (ipBox.Text.Trim().Length < 7) { Log("Erst die IP-Adresse eintragen und 'Verbinden' klicken."); return; }
            new LiveForm(Shell, Dev, dataDir).Show(this);
        }

        void LoadApps()
        {
            if (!Ready()) return;
            string r = Shell("pm list packages -3");
            List<string> pk = new List<string>();
            foreach (string line in r.Split('\n'))
            {
                string t = line.Trim();
                if (t.StartsWith("package:")) pk.Add(t.Substring(8));
            }
            pk.RemoveAll(delegate(string p) { return p.Contains(".overlay."); }); // Sprach-Overlays sind keine Apps
            Dictionary<string, string> labels = AppLabels();
            List<AppEntry> apps = new List<AppEntry>();
            foreach (string p in pk)
            {
                string n;
                if (!labels.TryGetValue(p, out n) || n.Length == 0) n = p;
                apps.Add(new AppEntry { Package = p, Name = n });
            }
            apps.Sort(delegate(AppEntry a, AppEntry b) { return string.Compare(a.Name, b.Name, StringComparison.CurrentCultureIgnoreCase); });
            foreach (AppEntry a in apps)
                if (apps.FindAll(delegate(AppEntry x) { return x.Name == a.Name; }).Count > 1) a.Show = a.Name + " (" + a.Package + ")";
            BeginInvoke(new Action(delegate { appList.Items.Clear(); foreach (AppEntry a in apps) appList.Items.Add(a); }));
            Log(apps.Count + " installierte Apps.");
        }

        class AppEntry
        {
            public string Package, Name, Show;
            public override string ToString() { return Show ?? Name; }
        }

        // App-Namen vom Fire TV holen (kleines Hilfsprogramm aus der Launcher-APK, ohne Installation).
        Dictionary<string, string> AppLabels()
        {
            Dictionary<string, string> d = new Dictionary<string, string>();
            string apk = Path.Combine(baseDir, "launcher.apk");
            if (!File.Exists(apk)) return d;
            const string remote = "/data/local/tmp/_denn_labels.apk";
            Dev("push \"" + apk + "\" " + remote);
            string r = Shell("CLASSPATH=" + remote + " app_process /system/bin de.denn.launcher.AppLabels");
            Shell("rm " + remote);
            foreach (string line in r.Split('\n'))
            {
                int i = line.IndexOf('\t');
                if (i > 0) d[line.Substring(0, i).Trim()] = line.Substring(i + 1).Trim();
            }
            return d;
        }

        void UninstallSelected()
        {
            AppEntry entry = appList.SelectedItem as AppEntry;
            string p = entry == null ? null : entry.Package;
            if (p == null) { Log("Erst eine App in der Liste auswählen."); return; }
            if (p == Pkg) { Log("Zum Entfernen des Launchers den Button 'Launcher komplett entfernen' nutzen."); return; }
            if (MessageBox.Show(this, entry.Name + " deinstallieren?\n(" + p + ")", "Deinstallieren", MessageBoxButtons.YesNo, MessageBoxIcon.Question) != DialogResult.Yes) return;
            Do("Deinstalliere " + entry.Name, delegate
            {
                if (!Ready()) return;
                Log(Dev("uninstall " + p));
                LoadApps();
            });
        }
    }
}
