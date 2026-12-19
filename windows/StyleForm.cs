// Hintergrund und Animationen des Launchers wählen; jede Auswahl erscheint sofort am Fernseher (Launcher ab 1.4.0).
using System;
using System.Collections;
using System.Collections.Generic;
using System.Drawing;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;

namespace DennLauncher
{
    class StyleForm : Form
    {
        const string StateFile = "/sdcard/Android/data/de.denn.launcher/files/remote/state.json";
        const string Remote = "am broadcast -n de.denn.launcher/.RemoteReceiver -a de.denn.launcher.REMOTE";

        readonly Func<string, string> shell;
        readonly object adbLock = new object();
        Label info;

        public StyleForm(Func<string, string> shell)
        {
            this.shell = shell;
            Text = "Hintergrund und Animationen - Fire TV";
            ClientSize = new Size(520, 480);
            StartPosition = FormStartPosition.CenterParent;
            FormBorderStyle = FormBorderStyle.FixedDialog; MaximizeBox = false;
            BackColor = ColorTranslator.FromHtml("#07080F"); ForeColor = Color.White;
            Font = new Font("Segoe UI", 10f);
            try { Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath); } catch { }
            info = new Label { Location = new Point(16, 12), Size = new Size(490, 40), ForeColor = ColorTranslator.FromHtml("#9AA5C4"), Text = "Lade vom Fire TV ..." };
            Controls.Add(info);
            Shown += delegate { ThreadPool.QueueUserWorkItem(delegate { Load_(); }); };
        }

        void SetInfo(string s)
        {
            if (IsDisposed) return;
            if (InvokeRequired) { BeginInvoke(new Action<string>(SetInfo), s); return; }
            info.Text = s;
        }

        void Load_()
        {
            try
            {
                string json;
                lock (adbLock)
                {
                    shell(Remote + " --es cmd export");
                    json = shell("cat " + StateFile).Trim();
                }
                Dictionary<string, object> root = json.StartsWith("{") ? new JavaScriptSerializer().Deserialize<Dictionary<string, object>>(json) : null;
                if (root == null || !root.ContainsKey("backgrounds"))
                {
                    SetInfo("Der Launcher auf dem Fire TV ist zu alt oder nicht installiert. Bitte zuerst 'Launcher installieren / aktualisieren'.");
                    return;
                }
                BeginInvoke(new Action(delegate { Build(root); }));
            }
            catch (Exception ex) { SetInfo("Fehler: " + ex.Message); }
        }

        void Send(string extras)
        {
            ThreadPool.QueueUserWorkItem(delegate
            {
                try { lock (adbLock) shell(Remote + " --es cmd style " + extras); }
                catch (Exception ex) { SetInfo("Nicht übertragen: " + ex.Message); }
            });
        }

        Label Header(string text, int x)
        {
            return new Label { Text = text, Location = new Point(x, 54), AutoSize = true, ForeColor = ColorTranslator.FromHtml("#22D3EE"), Font = new Font("Segoe UI", 11f, FontStyle.Bold) };
        }

        void Build(Dictionary<string, object> root)
        {
            info.Text = "Jede Auswahl erscheint sofort am Fernseher.";
            Controls.Add(Header("Hintergrund", 16));
            Controls.Add(Header("Animation", 290));

            Panel backgrounds = new Panel { Location = new Point(16, 86), Size = new Size(260, 320) };
            Controls.Add(backgrounds);
            int y = 0;
            foreach (object o in (IEnumerable)root["backgrounds"])
            {
                Dictionary<string, object> b = (Dictionary<string, object>)o;
                string id = (string)b["id"];
                RadioButton r = new RadioButton { Text = (string)b["name"], Location = new Point(2, y), AutoSize = true, Checked = id == (string)root["bg"] };
                r.Click += delegate { Send("--es bg '" + id + "'"); };
                backgrounds.Controls.Add(r);
                y += 28;
            }
            backgrounds.Height = y;
            if (y + 96 > ClientSize.Height) ClientSize = new Size(ClientSize.Width, y + 96);

            // eigene Flächen, damit Hintergrund und Animation getrennte Auswahlgruppen sind
            Panel animations = new Panel { Location = new Point(290, 86), Size = new Size(220, 260) };
            Controls.Add(animations);
            string current = "";
            foreach (object o in (IEnumerable)root["anim"]) { current = (string)o; break; }
            List<string[]> choices = new List<string[]> { new string[] { "", "Keine" } };
            foreach (object o in (IEnumerable)root["animations"])
            {
                Dictionary<string, object> a = (Dictionary<string, object>)o;
                choices.Add(new string[] { (string)a["id"], (string)a["name"] });
            }
            y = 0;
            foreach (string[] choice in choices)
            {
                string id = choice[0];
                RadioButton r = new RadioButton { Text = choice[1], Location = new Point(2, y), AutoSize = true, Checked = id == current };
                r.Click += delegate { Send("--es anim '" + (id.Length == 0 ? "-" : id) + "'"); };
                animations.Controls.Add(r);
                y += 28;
            }
        }
    }
}
