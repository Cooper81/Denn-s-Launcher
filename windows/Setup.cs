// Installer: entpackt eingebettetes payload.zip, legt Verknüpfungen + Deinstallations-Eintrag an.
// Aufruf mit /uninstall entfernt alles wieder.
using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Windows.Forms;
using Microsoft.Win32;

static class Setup
{
    const string AppName = "Denn's Launcher Manager";
    const string UninstKey = @"Software\Microsoft\Windows\CurrentVersion\Uninstall\DennLauncherManager";

    [STAThread]
    static void Main(string[] args)
    {
        Application.EnableVisualStyles();
        if (args.Length > 0 && args[0].ToLower() == "/uninstall") { Uninstall(); return; }
        Application.Run(new InstallForm());
    }

    static string Lnk(Environment.SpecialFolder f) { return Path.Combine(Environment.GetFolderPath(f), AppName + ".lnk"); }

    public static void MakeShortcut(string lnk, string target, string workDir)
    {
        Type t = Type.GetTypeFromProgID("WScript.Shell");
        object sh = Activator.CreateInstance(t);
        object sc = t.InvokeMember("CreateShortcut", BindingFlags.InvokeMethod, null, sh, new object[] { lnk });
        Type st = sc.GetType();
        st.InvokeMember("TargetPath", BindingFlags.SetProperty, null, sc, new object[] { target });
        st.InvokeMember("WorkingDirectory", BindingFlags.SetProperty, null, sc, new object[] { workDir });
        st.InvokeMember("Save", BindingFlags.InvokeMethod, null, sc, null);
    }

    // Beendet Manager und ADB-Server, die Dateien im Zielordner sperren könnten.
    static void StopRunning(string dir)
    {
        string adb = Path.Combine(dir, @"platform-tools\adb.exe");
        if (File.Exists(adb))
        {
            try
            {
                ProcessStartInfo psi = new ProcessStartInfo(adb, "kill-server");
                psi.CreateNoWindow = true; psi.UseShellExecute = false;
                Process p = Process.Start(psi); p.WaitForExit(5000);
            }
            catch { }
        }
        foreach (string name in new string[] { "adb", "DennLauncherManager" })
        {
            foreach (Process p in Process.GetProcessesByName(name))
            {
                try
                {
                    string exe = p.MainModule.FileName;
                    if (exe.StartsWith(dir, StringComparison.OrdinalIgnoreCase)) { p.Kill(); p.WaitForExit(3000); }
                }
                catch { }
            }
        }
    }

    public static void Install(string dir, bool desktop)
    {
        StopRunning(dir);
        Directory.CreateDirectory(dir);
        string zip =Path.Combine(Path.GetTempPath(), "denn_payload.zip");
        using (Stream s = Assembly.GetExecutingAssembly().GetManifestResourceStream("payload.zip"))
        using (FileStream f = File.Create(zip)) { s.CopyTo(f); }
        using (ZipArchive a = ZipFile.OpenRead(zip))
        {
            foreach (ZipArchiveEntry e in a.Entries)
            {
                string dest = Path.Combine(dir, e.FullName.Replace('/', Path.DirectorySeparatorChar));
                if (e.FullName.EndsWith("/")) { Directory.CreateDirectory(dest); continue; }
                Directory.CreateDirectory(Path.GetDirectoryName(dest));
                e.ExtractToFile(dest, true);
            }
        }
        File.Delete(zip);
        string setupCopy = Path.Combine(dir, "Setup.exe");
        File.Copy(Assembly.GetExecutingAssembly().Location, setupCopy, true);

        string exe = Path.Combine(dir, "DennLauncherManager.exe");
        MakeShortcut(Lnk(Environment.SpecialFolder.Programs), exe, dir);
        if (desktop) MakeShortcut(Lnk(Environment.SpecialFolder.DesktopDirectory), exe, dir);

        using (RegistryKey k = Registry.CurrentUser.CreateSubKey(UninstKey))
        {
            k.SetValue("DisplayName", AppName);
            k.SetValue("DisplayVersion", "1.0");
            k.SetValue("InstallLocation", dir);
            k.SetValue("UninstallString", "\"" + setupCopy + "\" /uninstall");
            k.SetValue("NoModify", 1);
            k.SetValue("NoRepair", 1);
        }
    }

    static void Uninstall()
    {
        if (MessageBox.Show(AppName + " deinstallieren?", "Deinstallation", MessageBoxButtons.YesNo, MessageBoxIcon.Question) != DialogResult.Yes) return;
        string dir = AppDomain.CurrentDomain.BaseDirectory.TrimEnd('\\');
        try { File.Delete(Lnk(Environment.SpecialFolder.Programs)); } catch { }
        try { File.Delete(Lnk(Environment.SpecialFolder.DesktopDirectory)); } catch { }
        try { Registry.CurrentUser.DeleteSubKeyTree(UninstKey, false); } catch { }
        ProcessStartInfo psi = new ProcessStartInfo("cmd.exe", "/c timeout /t 2 /nobreak >nul & rmdir /s /q \"" + dir + "\"");
        psi.CreateNoWindow = true; psi.UseShellExecute = false;
        Process.Start(psi);
        MessageBox.Show("Deinstalliert. Der Launcher auf dem Fire TV bleibt unberührt - dafür vorher im Manager 'Launcher komplett entfernen' nutzen.", AppName);
    }
}

class InstallForm : Form
{
    TextBox path; CheckBox desk; Button go;

    public InstallForm()
    {
        Text = "Setup - Denn's Launcher Manager";
        ClientSize = new Size(520, 210);
        Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        StartPosition = FormStartPosition.CenterScreen;
        FormBorderStyle = FormBorderStyle.FixedDialog; MaximizeBox = false;
        BackColor = ColorTranslator.FromHtml("#07080F"); ForeColor = Color.White;
        Font = new Font("Segoe UI", 10f);

        Controls.Add(new Label { Text = "Denn's Launcher Manager installieren", Font = new Font("Segoe UI", 14f, FontStyle.Bold), Location = new Point(20, 16), AutoSize = true });
        Controls.Add(new Label { Text = "Zielordner:", Location = new Point(22, 66), AutoSize = true });
        path = new TextBox { Location = new Point(22, 90), Width = 380, Text = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), @"Programs\DennLauncherManager") };
        Controls.Add(path);
        Button br = new Button { Text = "...", Location = new Point(410, 88), Size = new Size(40, 28), ForeColor = Color.Black, BackColor = Color.White };
        br.Click += delegate { using (FolderBrowserDialog d = new FolderBrowserDialog()) if (d.ShowDialog() == DialogResult.OK) path.Text = Path.Combine(d.SelectedPath, "DennLauncherManager"); };
        Controls.Add(br);
        desk = new CheckBox { Text = "Desktop-Verknüpfung anlegen", Location = new Point(22, 126), AutoSize = true, Checked = true };
        Controls.Add(desk);
        go = new Button { Text = "Installieren", Location = new Point(360, 160), Size = new Size(140, 36), BackColor = ColorTranslator.FromHtml("#22D3EE"), ForeColor = Color.Black, FlatStyle = FlatStyle.Flat };
        go.Click += delegate
        {
            try
            {
                Setup.Install(path.Text, desk.Checked);
                if (MessageBox.Show("Installation abgeschlossen. Jetzt starten?", "Fertig", MessageBoxButtons.YesNo) == DialogResult.Yes)
                    Process.Start(Path.Combine(path.Text, "DennLauncherManager.exe"));
                Close();
            }
            catch (Exception ex) { MessageBox.Show(ex.Message, "Fehler", MessageBoxButtons.OK, MessageBoxIcon.Error); }
        };
        Controls.Add(go);
    }
}
