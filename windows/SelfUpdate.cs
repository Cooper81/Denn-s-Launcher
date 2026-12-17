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
        public const string Version = "1.2.0";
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
                    foreach (object o in (System.Collections.IEnumerable)rel["assets"])
                    {
                        Dictionary<string, object> a = (Dictionary<string, object>)o;
                        if ((string)a["name"] == Asset) url = (string)a["browser_download_url"];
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

                    DialogResult answer = DialogResult.Cancel;
                    owner.Invoke(new Action(delegate { answer = Ask(owner, version, notes, !manual); }));
                    if (answer == DialogResult.Ignore) { File.WriteAllText(skipFile, version); return; }
                    if (answer != DialogResult.OK) return;

                    log("Lade Update " + version + " ...");
                    string file = Path.Combine(Path.GetTempPath(), "DennLauncher-Setup-" + version + ".exe");
                    using (WebClient wc = Client()) wc.DownloadFile(url, file);
                    if (sums != null) Verify(file, Get(sums));
                    Process.Start(file);
                    owner.Invoke(new Action(owner.Close));
                }
                catch (Exception ex)
                {
                    if (manual) log("Update nicht möglich: " + ex.Message);
                }
            });
        }

        static WebClient Client()
        {
            WebClient wc = new WebClient();
            wc.Headers[HttpRequestHeader.UserAgent] = "DennLauncherManager";
            wc.Encoding = Encoding.UTF8;
            return wc;
        }

        static string Get(string url) { using (WebClient wc = Client()) return wc.DownloadString(url); }

        static bool IsNewer(string remote, string local)
        {
            System.Version r, l;
            return System.Version.TryParse(remote, out r) && System.Version.TryParse(local, out l) && r > l;
        }

        static void Verify(string file, string sums)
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

        static DialogResult Ask(Form owner, string version, string notes, bool canSkip)
        {
            using (Form f = new Form())
            {
                f.Text = "Update auf " + version;
                f.ClientSize = new Size(520, 360);
                f.StartPosition = FormStartPosition.CenterParent;
                f.FormBorderStyle = FormBorderStyle.FixedDialog; f.MaximizeBox = false; f.MinimizeBox = false;
                f.BackColor = ColorTranslator.FromHtml("#07080F"); f.ForeColor = Color.White;
                f.Font = new Font("Segoe UI", 10f);
                f.Controls.Add(new Label { Text = "Installiert: " + Version + "\r\nDas ist neu in " + version + ":", Location = new Point(16, 14), AutoSize = true });
                TextBox box = new TextBox { Text = notes, Multiline = true, ReadOnly = true, ScrollBars = ScrollBars.Vertical, Location = new Point(16, 64), Size = new Size(488, 230), BackColor = ColorTranslator.FromHtml("#151A2B"), ForeColor = Color.White, BorderStyle = BorderStyle.None, TabStop = false };
                f.Controls.Add(box);
                Add(f, "Jetzt aktualisieren", 16, DialogResult.OK, ColorTranslator.FromHtml("#8B5CF6"));
                Add(f, "Später", 186, DialogResult.Cancel, ColorTranslator.FromHtml("#151A2B"));
                if (canSkip) Add(f, "Überspringen", 356, DialogResult.Ignore, ColorTranslator.FromHtml("#151A2B"));
                return f.ShowDialog(owner);
            }
        }

        static void Add(Form f, string text, int x, DialogResult result, Color back)
        {
            f.Controls.Add(new Button { Text = text, Location = new Point(x, 308), Size = new Size(148, 36), DialogResult = result, FlatStyle = FlatStyle.Flat, BackColor = back });
        }
    }
}
