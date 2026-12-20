// Selbst-Update des Windows-Managers über das neueste GitHub-Release.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Net;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace DennLauncher
{
    static class SelfUpdate
    {
        public const string Version = "1.6.0";
        const string Latest = "https://api.github.com/repos/Cooper81/Denn-s-Launcher/releases/latest";
        const string Asset = "DennLauncher-Setup.exe";

        // manual = false: still bleiben, wenn es nichts Neues gibt oder kein Internet da ist
        public static void Check(Form owner, string dataDir, bool manual, Action<string> log)
        {
            if (manual) log("Suche nach Updates ...");
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072;
                    System.Web.Script.Serialization.JavaScriptSerializer js = new System.Web.Script.Serialization.JavaScriptSerializer();
                    js.MaxJsonLength = int.MaxValue;
                    Dictionary<string, object> rel = js.Deserialize<Dictionary<string, object>>(Get(Latest));
                    string version = ((string)rel["tag_name"]).TrimStart('v');
                    string url = null, sums = null;
                    long size = 0;
                    foreach (object o in (System.Collections.IEnumerable)rel["assets"])
                    {
                        Dictionary<string, object> a = (Dictionary<string, object>)o;
                        if ((string)a["name"] == Asset) { url = (string)a["browser_download_url"]; size = Convert.ToInt64(a["size"]); }
                        if ((string)a["name"] == "SHA256SUMS.txt") sums = (string)a["browser_download_url"];
                    }
                    if (url == null || !IsNewer(version, Version))
                    {
                        if (manual) log("Version " + Version + " ist auf dem neuesten Stand.");
                        return;
                    }
                    string skipFile = Path.Combine(dataDir, "skipped.txt");
                    if (!manual && File.Exists(skipFile) && File.ReadAllText(skipFile).Trim() == version) return;
                    string notes = (rel["body"] as string ?? "").Replace("**", "").Replace("\r", "").Trim().Replace("\n", "\r\n");

                    owner.Invoke(new Action(delegate
                    {
                        using (UpdateForm form = new UpdateForm(version, Version, Asset, size, notes, !manual,
                            delegate { File.WriteAllText(skipFile, version); }, url, sums))
                        {
                            // OK = Setup wurde gestartet, der Manager muss sich beenden
                            if (form.ShowDialog(owner) == DialogResult.OK) owner.Close();
                        }
                    }));
                }
                catch (Exception ex)
                {
                    if (manual) log("Update nicht möglich: " + ex.Message);
                }
            });
        }

        internal static WebClient Client()
        {
            WebClient wc = new WebClient();
            wc.Headers[HttpRequestHeader.UserAgent] = "DennLauncherManager";
            wc.Encoding = Encoding.UTF8;
            return wc;
        }

        internal static string Get(string url) { using (WebClient wc = Client()) return wc.DownloadString(url); }

        static bool IsNewer(string remote, string local)
        {
            System.Version r, l;
            return System.Version.TryParse(remote, out r) && System.Version.TryParse(local, out l) && r > l;
        }

        internal static void Verify(string file, string sums)
        {
            foreach (string line in sums.Split('\n'))
            {
                string[] p = line.Trim().Split(new char[] { ' ', '*' }, StringSplitOptions.RemoveEmptyEntries);
                if (p.Length < 2 || p[p.Length - 1] != Asset) continue;
                using (System.Security.Cryptography.SHA256 sha = System.Security.Cryptography.SHA256.Create())
                using (FileStream fs = File.OpenRead(file))
                {
                    string actual = BitConverter.ToString(sha.ComputeHash(fs)).Replace("-", "").ToLower();
                    if (actual == p[0].ToLower()) return;
                }
                File.Delete(file);
                throw new Exception("Prüfsumme stimmt nicht - Download verworfen.");
            }
        }
    }

    /// <summary>Update-Fenster im Aussehen von Denn's IPTV.</summary>
    class UpdateForm : Form
    {
        static readonly Color Surface = ColorTranslator.FromHtml("#131523");
        static readonly Color Outline = ColorTranslator.FromHtml("#34385A");
        static readonly Color Muted = ColorTranslator.FromHtml("#A3A7CB");
        static readonly Color Cyan = ColorTranslator.FromHtml("#22D3EE");

        readonly string url, sums, version;
        readonly Label message;
        readonly Panel barBack, barFill;
        readonly PillButton skip, later, update, cancel;
        WebClient client;
        string file;

        public UpdateForm(string version, string installed, string fileName, long size, string notes, bool canSkip, Action onSkip, string url, string sums)
        {
            this.url = url; this.sums = sums; this.version = version;
            Text = "Update auf " + version;
            FormBorderStyle = FormBorderStyle.None;
            StartPosition = FormStartPosition.CenterParent;
            ClientSize = new Size(560, 500);
            BackColor = Surface; ForeColor = ColorTranslator.FromHtml("#F5F6FD");
            Font = new Font("Segoe UI", 10.5f);
            Region = new Region(PillButton.Round(new Rectangle(0, 0, 560, 500), 28));
            Paint += delegate(object s, PaintEventArgs e)
            {
                e.Graphics.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.AntiAlias;
                using (Pen pen = new Pen(Outline, 2)) e.Graphics.DrawPath(pen, PillButton.Round(new Rectangle(1, 1, 557, 497), 28));
            };

            Controls.Add(new Label { Text = "\u2913", ForeColor = Cyan, Font = new Font("Segoe UI Symbol", 22f, FontStyle.Bold), Location = new Point(28, 20), Size = new Size(40, 46) });
            Controls.Add(new Label { Text = "Update auf " + version, Font = new Font("Segoe UI", 18f), Location = new Point(76, 26), AutoSize = true });
            Controls.Add(new Label { Text = "Installiert: " + installed, ForeColor = Muted, Location = new Point(30, 82), AutoSize = true });
            Controls.Add(new Label { Text = "Datei: " + fileName + " (" + (size / 1048576.0).ToString("0.0") + " MB)", ForeColor = Muted, Location = new Point(30, 112), AutoSize = true });
            Controls.Add(new Label { Text = "Das ist neu", Font = new Font("Segoe UI", 12f, FontStyle.Bold), Location = new Point(30, 148), AutoSize = true });

            List<string> lines = new List<string>();
            foreach (string line in notes.Replace("\r", "").Split('\n')) lines.Add(line.StartsWith("- ") ? "\u2022 " + line.Substring(2) : line);
            TextBox box = new TextBox { Text = string.Join("\r\n", lines.ToArray()), Multiline = true, ReadOnly = true, TabStop = false, BorderStyle = BorderStyle.None, BackColor = Surface, ForeColor = Muted, Location = new Point(30, 182), Size = new Size(500, 170) };
            box.ScrollBars = TextRenderer.MeasureText(box.Text, Font, new Size(480, 0), TextFormatFlags.WordBreak | TextFormatFlags.TextBoxControl).Height > 170 ? ScrollBars.Vertical : ScrollBars.None;
            Controls.Add(box);

            barBack = new Panel { Location = new Point(30, 366), Size = new Size(500, 5), BackColor = Outline, Visible = false };
            barFill = new Panel { Location = new Point(0, 0), Size = new Size(0, 5), BackColor = Cyan };
            barBack.Controls.Add(barFill);
            Controls.Add(barBack);
            message = new Label { Location = new Point(30, 380), Size = new Size(500, 50) };
            Controls.Add(message);

            update = new PillButton("\u2913  Jetzt aktualisieren", true) { Bounds = new Rectangle(326, 436, 206, 44) };
            later = new PillButton("Sp\u00e4ter", false) { Bounds = new Rectangle(204, 436, 112, 44) };
            skip = new PillButton("\u00dcberspringen", false) { Bounds = new Rectangle(50, 436, 144, 44), Visible = canSkip };
            cancel = new PillButton("Abbrechen", false) { Bounds = new Rectangle(400, 436, 132, 44), Visible = false };
            skip.Click += delegate { onSkip(); Close(); };
            later.Click += delegate { Close(); };
            update.Click += delegate { Start(); };
            cancel.Click += delegate { if (client != null) client.CancelAsync(); };
            Controls.AddRange(new Control[] { skip, later, update, cancel });
            Shown += delegate { update.Focus(); };
            KeyPreview = true;
            KeyDown += delegate(object s, KeyEventArgs e) { if (e.KeyCode == Keys.Escape) Close(); };
            FormClosing += delegate { if (client != null) client.CancelAsync(); };
        }

        void Loading(bool on)
        {
            barBack.Visible = on;
            cancel.Visible = on;
            update.Visible = later.Visible = !on;
            if (on) skip.Visible = false;
        }

        void Start()
        {
            file = Path.Combine(Path.GetTempPath(), "DennLauncher-Setup-" + version + ".exe");
            Loading(true);
            barFill.Width = 0;
            message.Text = "Wird geladen \u2026 0 %";
            client = SelfUpdate.Client();
            client.DownloadProgressChanged += delegate(object s, DownloadProgressChangedEventArgs e)
            {
                if (IsDisposed) return;
                barFill.Width = barBack.Width * e.ProgressPercentage / 100;
                message.Text = "Wird geladen \u2026 " + e.ProgressPercentage + " %";
            };
            client.DownloadFileCompleted += delegate(object s, System.ComponentModel.AsyncCompletedEventArgs e)
            {
                if (IsDisposed) return;
                try
                {
                    if (e.Cancelled) { Loading(false); message.Text = ""; return; }
                    if (e.Error != null) throw e.Error;
                    if (sums != null) SelfUpdate.Verify(file, SelfUpdate.Get(sums));
                    Process.Start(file);
                    DialogResult = DialogResult.OK;
                }
                catch (Exception ex)
                {
                    Loading(false);
                    message.Text = "Update fehlgeschlagen: " + ex.Message;
                }
            };
            client.DownloadFileAsync(new Uri(url), file);
        }
    }

    /// <summary>Runder Knopf wie in der IPTV-App: Hauptknopf mit Verlauf, angew\u00e4hlt mit Verlaufsrand.</summary>
    class PillButton : Button
    {
        readonly bool primary;
        bool hover;

        public PillButton(string text, bool primary)
        {
            this.primary = primary;
            Text = text;
            Font = new Font("Segoe UI", 10.5f, FontStyle.Bold);
            FlatStyle = FlatStyle.Flat; FlatAppearance.BorderSize = 0;
            Cursor = Cursors.Hand;
            MouseEnter += delegate { hover = true; Invalidate(); };
            MouseLeave += delegate { hover = false; Invalidate(); };
        }

        public static System.Drawing.Drawing2D.GraphicsPath Round(Rectangle r, int d)
        {
            System.Drawing.Drawing2D.GraphicsPath p = new System.Drawing.Drawing2D.GraphicsPath();
            p.AddArc(r.X, r.Y, d, d, 180, 90);
            p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
            p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
            p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
            p.CloseFigure();
            return p;
        }

        static void Fill(Graphics g, Rectangle r, string a, string b, string c)
        {
            using (System.Drawing.Drawing2D.LinearGradientBrush brush = new System.Drawing.Drawing2D.LinearGradientBrush(r, Color.Black, Color.Black, 0f))
            {
                System.Drawing.Drawing2D.ColorBlend blend = new System.Drawing.Drawing2D.ColorBlend(3);
                blend.Colors = new Color[] { ColorTranslator.FromHtml(a), ColorTranslator.FromHtml(b), ColorTranslator.FromHtml(c) };
                blend.Positions = new float[] { 0f, 0.5f, 1f };
                brush.InterpolationColors = blend;
                using (System.Drawing.Drawing2D.GraphicsPath p = Round(r, r.Height)) g.FillPath(brush, p);
            }
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            Graphics g = e.Graphics;
            g.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.AntiAlias;
            g.Clear(Parent.BackColor);
            Rectangle all = new Rectangle(0, 0, Width - 1, Height - 1);
            bool active = hover || Focused;
            if (active) Fill(g, all, "#22D3EE", "#8B5CF6", "#EC4899");
            Rectangle inner = active ? Rectangle.Inflate(all, -3, -3) : all;
            if (primary) Fill(g, inner, "#0E9DB5", "#7C4DEB", "#D6337F");
            else if (active) Fill(g, inner, "#155E73", "#27477E", "#3B3589");
            else
            {
                using (System.Drawing.Drawing2D.GraphicsPath p = Round(inner, inner.Height))
                using (SolidBrush b = new SolidBrush(ColorTranslator.FromHtml("#20233A")))
                using (Pen pen = new Pen(ColorTranslator.FromHtml("#34385A")))
                {
                    g.FillPath(b, p);
                    g.DrawPath(pen, p);
                }
            }
            TextRenderer.DrawText(g, Text, Font, all, Color.White, TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
        }
    }
}
