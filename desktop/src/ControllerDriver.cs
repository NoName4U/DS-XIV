using System;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.Threading.Tasks;

namespace DsxivDesktop
{
    /// <summary>
    /// Windows: installs ViGEmBus, the driver Sunshine uses to give the handheld's buttons to games as an Xbox controller.
    /// Its last release (1.22.0, 2023): it's retired, but still works on Windows 10 and 11, and FFXIV needs no more than
    /// an Xbox controller. (Sunshine's newer Virtual HID Driver needs a paid license; Sunshine prefers it when licensed.)
    /// Pinned to that file, checked by its SHA-256; Windows asks for permission once.
    /// </summary>
    public static class ControllerDriver
    {
        const string Url = "https://github.com/nefarius/ViGEmBus/releases/download/v1.22.0/ViGEmBus_1.22.0_x64_x86_arm64.exe";
        const string Sha = "89220a7865076b342892f98865f3499fb7c4cfd673159e89d352c360fd014c6a";
        const long Size = 6278576;

        /// <summary>Installs it. Returns null when installed, "restart" when Windows wants a restart to finish, else an error.</summary>
        public static async Task<string> Install(IProgress<string> say)
        {
            if (!OperatingSystem.IsWindows()) return "Only for Windows.";
            var dir = Path.Combine(Path.GetTempPath(), "DS-XIV");
            Directory.CreateDirectory(dir);
            var file = Path.Combine(dir, "ViGEmBus_1.22.0_x64_x86_arm64.exe");
            try
            {
                Log.I("controller: downloading ViGEmBus 1.22.0");
                await SunshineInstall.Download(Url, file, Size, Sha, say, "the controller driver").ConfigureAwait(false);
                say.Report("Installing the controller driver: allow it in Windows' prompt...");
                int code;
                try
                {
                    // its own installer, with a progress bar and no questions; "runas" shows Windows' permission prompt
                    var psi = new ProcessStartInfo(file, "/passive /norestart") { UseShellExecute = true, Verb = "runas" };
                    using (var p = Process.Start(psi))
                    {
                        await p.WaitForExitAsync().ConfigureAwait(false);
                        code = p.ExitCode;
                    }
                }
                catch (Win32Exception e) when (e.NativeErrorCode == 1223)
                {
                    return "Windows' permission prompt was declined. Click Install driver again and choose Yes.";
                }
                Log.I("controller: ViGEmBus installer exit code " + code);
                if (code == 1602) return "The install was cancelled.";
                bool installed = Platform.ControllerStatus() == "ok";
                if (code == 3010 || code == 1641) return "restart";
                if (code != 0 && !installed) return "The driver's installer stopped with code " + code + ".";
                if (!installed) return "The installer finished, but Windows doesn't list the driver yet. Restart the PC, then check again.";
                return null;
            }
            catch (Exception e)
            {
                Log.W("controller driver: " + e);
                return e.Message;
            }
            finally { try { File.Delete(file); } catch (Exception) { } }
        }
    }
}
