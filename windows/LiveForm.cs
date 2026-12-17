// Live-Ansicht des Fire-TV-Launchers: Raster wie auf dem Fernseher. Ziehen = verschieben,
// Klick = ausblenden / deinstallieren. Änderungen erscheinen sofort am TV (Fernsteuerung im Launcher ab 1.2.0).
using System;
using System.Collections;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;

namespace DennLauncher
{
    class LiveForm : Form
    {
        const string Pkg = "de.denn.launcher";
        const string Dir = "/sdcard/Android/data/de.denn.launcher/files/remote";
        const string Remote = "am broadcast -n de.denn.launcher/.RemoteReceiver -a de.denn.launcher.REMOTE";

        static readonly Color Bg = ColorTranslator.FromHtml("#07080F");
        static readonly Color Card = ColorTranslator.FromHtml("#151A2B");
        static readonly Color Cyan = ColorTranslator.FromHtml("#22D3EE");
        static readonly Color Dim = ColorTranslator.FromHtml("#9AA5C4");

        class AppItem { public string Pkg, Label; }

        readonly Func<string, string> shell, dev;
        readonly string iconDir;
        readonly List<AppItem> visible = new List<AppItem>();
        readonly List<AppItem> hidden = new List<AppItem>();
        readonly object adbLock = new object();
        readonly Dictionary<string, Image> images = new Dictionary<string, Image>();

        bool showHidden, dragging, downActive;
        string lastState = "";
        int busy;
        Point downPoint;
        AppItem menuApp;

        FlowLayoutPanel flow;
        Button tabVisible, tabHidden;
        Label info;
        ContextMenuStrip menu;
        ToolStripMenuItem hideItem;
        System.Windows.Forms.Timer timer;

        public LiveForm(Func<string, string> shell, Func<string, string> dev, string dataDir)
        {
            this.shell = shell; this.dev = dev;
            iconDir = Path.Combine(dataDir, "icons");
            Text = "Live-Ansicht - Fire TV";
            ClientSize = new Size(820, 640);
            StartPosition = FormStartPosition.CenterParent;
            BackColor = Bg; ForeColor = Color.White;
            Font = new Font("Segoe UI", 10f);
            try { Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath); } catch { }
            BuildUi();
            Shown += delegate { Reload(true); };
            timer = new System.Windows.Forms.Timer { Interval = 5000 };
            timer.Tick += delegate { if (busy == 0 && !dragging) Reload(false); };
            timer.Start();
            FormClosed += delegate { timer.Stop(); foreach (Image i in images.Values) i.Dispose(); };
        }

        // ------------------------------------------------------------ UI

        void BuildUi()
        {
            tabVisible = Tab(14, delegate { showHidden = false; Populate(); });
            tabHidden = Tab(170, delegate { showHidden = true; Populate(); });
            Button refresh = new Button { Text = "Neu laden", Location = new Point(686, 12), Size = new Size(120, 36), FlatStyle = FlatStyle.Flat, BackColor = Card, ForeColor = Color.White, Cursor = Cursors.Hand };
            refresh.FlatAppearance.BorderSize = 0;
            refresh.Click += delegate { Reload(true); };
            info = new Label { Location = new Point(14, 54), Size = new Size(792, 22), ForeColor = Dim, Font = new Font("Segoe UI", 9f) };
            flow = new FlowLayoutPanel { Location = new Point(10, 82), Size = new Size(800, 548), AutoScroll = true, AllowDrop = true, BackColor = Bg };
            flow.DragEnter += delegate(object s, DragEventArgs e) { e.Effect = DragDropEffects.Move; };
            flow.DragOver += OnDragOver;
            Controls.AddRange(new Control[] { tabVisible, tabHidden, refresh, info, flow });

            menu = new ContextMenuStrip();
            hideItem = new ToolStripMenuItem("Ausblenden");
            hideItem.Click += delegate { ToggleHidden(menuApp); };
            ToolStripMenuItem uninstall = new ToolStripMenuItem("Deinstallieren ...");
            uninstall.Click += delegate { Uninstall(menuApp); };
            menu.Items.Add(hideItem); menu.Items.Add(uninstall);
            SetInfo("Lade vom Fire TV ...");
        }

        Button Tab(int x, EventHandler click)
        {
            Button b = new Button { Location = new Point(x, 12), Size = new Size(150, 36), FlatStyle = FlatStyle.Flat, Cursor = Cursors.Hand };
            b.FlatAppearance.BorderSize = 0;
            b.Click += click;
            return b;
        }

        void StyleTab(Button b, string text, bool selected)
        {
            b.Text = text;
            b.BackColor = selected ? Cyan : Card;
            b.ForeColor = selected ? Bg : Color.White;
            b.Font = new Font("Segoe UI", 10f, selected ? FontStyle.Bold : FontStyle.Regular);
        }

        void SetInfo(string s)
        {
            if (InvokeRequired) { BeginInvoke(new Action<string>(SetInfo), s); return; }
            info.Text = s;
        }

        void Populate()
        {
            StyleTab(tabVisible, "Sichtbar (" + visible.Count + ")", !showHidden);
            StyleTab(tabHidden, "Ausgeblendet (" + hidden.Count + ")", showHidden);
            if (info.Text.Length == 0 || info.Text.StartsWith("Ziehen") || info.Text.StartsWith("Klicken"))
                SetInfo(showHidden ? "Klicken zum Einblenden oder Deinstallieren." : "Ziehen zum Verschieben, Klicken für Ausblenden oder Deinstallieren.");
            flow.SuspendLayout();
            foreach (Control c in flow.Controls) c.Dispose();
            flow.Controls.Clear();
            foreach (AppItem a in (showHidden ? hidden : visible)) flow.Controls.Add(BuildCard(a));
            flow.ResumeLayout();
        }

        Control BuildCard(AppItem a)
        {
            Panel card = new Panel { Size = new Size(150, 120), BackColor = Card, Margin = new Padding(6), Tag = a };
            PictureBox pic = new PictureBox { Location = new Point(7, 7), Size = new Size(136, 77), SizeMode = PictureBoxSizeMode.Zoom, Image = Icon_(a.Pkg) };
            Label name = new Label { Text = a.Label, Location = new Point(4, 90), Size = new Size(142, 24), TextAlign = ContentAlignment.MiddleCenter, AutoEllipsis = true, ForeColor = Color.White, Font = new Font("Segoe UI", 9f) };
            card.Controls.Add(pic); card.Controls.Add(name);
            foreach (Control c in new Control[] { card, pic, name })
            {
                c.MouseDown += delegate(object s, MouseEventArgs e) { downActive = true; downPoint = Cursor.Position; };
                c.MouseMove += delegate(object s, MouseEventArgs e)
                {
                    if (!downActive || e.Button != MouseButtons.Left || showHidden) return;
                    Size d = SystemInformation.DragSize;
                    if (Math.Abs(Cursor.Position.X - downPoint.X) < d.Width && Math.Abs(Cursor.Position.Y - downPoint.Y) < d.Height) return;
                    downActive = false; dragging = true;
                    card.BackColor = ColorTranslator.FromHtml("#1F2742");
                    card.DoDragDrop(card, DragDropEffects.Move);
                    card.BackColor = Card;
                    dragging = false;
                    ApplyFlowOrder();
                };
                c.MouseUp += delegate(object s, MouseEventArgs e)
                {
                    if (!downActive) return;
                    downActive = false;
                    menuApp = a;
                    hideItem.Text = showHidden ? "Einblenden" : "Ausblenden";
                    menu.Show(Cursor.Position);
                };
            }
            return card;
        }

        Image Icon_(string pkg)
        {
            Image img;
            if (images.TryGetValue(pkg, out img)) return img;
            string f = Path.Combine(iconDir, pkg + ".png");
            if (File.Exists(f))
                using (Image tmp = Image.FromFile(f)) img = new Bitmap(tmp);
            images[pkg] = img;
            return img;
        }

        void OnDragOver(object sender, DragEventArgs e)
        {
            e.Effect = DragDropEffects.Move;
            Panel dragged = e.Data.GetData(typeof(Panel)) as Panel;
            if (dragged == null) return;
            Control target = flow.GetChildAtPoint(flow.PointToClient(new Point(e.X, e.Y)));
            if (target == null || target == dragged) return;
            flow.Controls.SetChildIndex(dragged, flow.Controls.GetChildIndex(target));
        }

        // ------------------------------------------------------------ Änderungen

        void ApplyFlowOrder()
        {
            visible.Clear();
            foreach (Control c in flow.Controls) visible.Add((AppItem)c.Tag);
            Apply();
        }

        void ToggleHidden(AppItem a)
        {
            if (showHidden) { hidden.Remove(a); visible.Add(a); }
            else { visible.Remove(a); hidden.Add(a); }
            Populate();
            Apply();
        }

        static string Csv(List<AppItem> l)
        {
            List<string> p = new List<string>();
            foreach (AppItem a in l) p.Add(a.Pkg);
            return p.Count == 0 ? "-" : string.Join(",", p.ToArray());
        }

        void Apply()
        {
            string cmd = Remote + " --es cmd apply --es order '" + Csv(visible) + "' --es hidden '" + Csv(hidden) + "'";
            Interlocked.Increment(ref busy);
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    lock (adbLock)
                    {
                        shell(cmd);
                        lastState = shell("cat " + Dir + "/state.json");
                    }
                }
                catch (Exception ex) { SetInfo("Änderung nicht übertragen: " + ex.Message); }
                finally { Interlocked.Decrement(ref busy); }
            });
        }

        void Uninstall(AppItem a)
        {
            if (MessageBox.Show(this, a.Label + " (" + a.Pkg + ") vom Fire TV deinstallieren?", "Deinstallieren", MessageBoxButtons.YesNo, MessageBoxIcon.Question) != DialogResult.Yes) return;
            Interlocked.Increment(ref busy);
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    string r;
                    lock (adbLock)
                    {
                        r = shell("pm uninstall " + a.Pkg);
                        if (r.Contains("Success"))
                        {
                            shell(Remote + " --es cmd export");
                            lastState = shell("cat " + Dir + "/state.json");
                        }
                    }
                    BeginInvoke(new Action(delegate
                    {
                        if (r.Contains("Success")) { visible.Remove(a); hidden.Remove(a); Populate(); SetInfo(a.Label + " deinstalliert."); }
                        else SetInfo(a.Label + " lässt sich nicht deinstallieren: " + r);
                    }));
                }
                catch (Exception ex) { SetInfo("Fehler: " + ex.Message); }
                finally { Interlocked.Decrement(ref busy); }
            });
        }

        // ------------------------------------------------------------ Vom Fire TV holen

        void Reload(bool full)
        {
            if (full) SetInfo("Lade vom Fire TV ...");
            Interlocked.Increment(ref busy);
            ThreadPool.QueueUserWorkItem(delegate
            {
                try { Refresh(full); }
                catch (Exception ex) { if (full) SetInfo("Fehler: " + ex.Message); }
                finally { Interlocked.Decrement(ref busy); }
            });
        }

        void Refresh(bool full)
        {
            List<AppItem> v = new List<AppItem>(), h = new List<AppItem>();
            bool missing = false;
            lock (adbLock)
            {
                if (full) shell(Remote + " --es cmd export --ez icons true");
                string json = shell("cat " + Dir + "/state.json").Trim();
                if (!json.StartsWith("{"))
                {
                    SetInfo("Der Launcher auf dem Fire TV ist zu alt oder nicht installiert. Bitte zuerst 'Launcher installieren / aktualisieren'.");
                    return;
                }
                if (json == lastState && !full) return;
                JavaScriptSerializer js = new JavaScriptSerializer();
                Dictionary<string, object> root = js.Deserialize<Dictionary<string, object>>(json);
                foreach (object o in (IEnumerable)root["apps"])
                {
                    Dictionary<string, object> d = (Dictionary<string, object>)o;
                    AppItem a = new AppItem { Pkg = (string)d["p"], Label = (string)d["l"] };
                    ((int)d["h"] == 1 ? h : v).Add(a);
                    if (!File.Exists(Path.Combine(iconDir, a.Pkg + ".png"))) missing = true;
                }
                if (full || missing) PullIcons(!full);
                lastState = json;
            }
            BeginInvoke(new Action(delegate
            {
                if (dragging || busy > 1) return;
                foreach (Image i in images.Values) if (i != null) i.Dispose();
                images.Clear();
                visible.Clear(); visible.AddRange(v);
                hidden.Clear(); hidden.AddRange(h);
                SetInfo("");
                Populate();
            }));
        }

        void PullIcons(bool exportFirst)
        {
            if (exportFirst) shell(Remote + " --es cmd export --ez icons true");
            string zip = Path.Combine(Path.GetTempPath(), "denn_icons.zip");
            if (File.Exists(zip)) File.Delete(zip);
            dev("pull " + Dir + "/icons.zip \"" + zip + "\"");
            if (!File.Exists(zip)) return;
            if (Directory.Exists(iconDir)) Directory.Delete(iconDir, true);
            ZipFile.ExtractToDirectory(zip, iconDir);
            File.Delete(zip);
        }
    }
}
