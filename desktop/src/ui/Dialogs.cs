using System.Threading.Tasks;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;

namespace DsxivDesktop.Ui
{
    /// <summary>Small question and message windows in the app's own look.</summary>
    public static class Dialogs
    {
        static Window Make(string title, string text, out StackPanel buttons)
        {
            var w = new Window
            {
                Title = "DS-XIV Desktop",
                Icon = App.Icon(),
                Width = 440,
                SizeToContent = SizeToContent.Height,
                CanResize = false,
                WindowStartupLocation = WindowStartupLocation.CenterOwner,
                ShowInTaskbar = false,
            };
            buttons = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 10, HorizontalAlignment = HorizontalAlignment.Right, Margin = new Thickness(0, 22, 0, 0) };
            var body = new StackPanel { Margin = new Thickness(26, 24) };
            body.Children.Add(new TextBlock { Text = title, Classes = { "h2" }, Margin = new Thickness(0, 0, 0, 10) });
            body.Children.Add(new TextBlock { Text = text, Classes = { "muted" }, FontSize = 14 });
            body.Children.Add(buttons);
            w.Content = body;
            return w;
        }

        static Button Btn(string text, bool primary)
        {
            var b = new Button { Content = text, MinWidth = 90, HorizontalContentAlignment = HorizontalAlignment.Center };
            if (primary) b.Classes.Add("primary");
            return b;
        }

        /// <summary>a message on its own (when there is no window to put it over)</summary>
        public static Window Message(string title, string text)
        {
            var w = Make(title, text, out var buttons);
            w.WindowStartupLocation = WindowStartupLocation.CenterScreen;
            w.ShowInTaskbar = true;
            var ok = Btn("OK", true);
            ok.Click += (s, e) => w.Close();
            buttons.Children.Add(ok);
            return w;
        }

        public static async Task Alert(Window owner, string title, string text)
        {
            var w = Make(title, text, out var buttons);
            var ok = Btn("OK", true);
            ok.Click += (s, e) => w.Close();
            buttons.Children.Add(ok);
            if (owner != null && owner.IsVisible) await w.ShowDialog(owner);
            else { w.WindowStartupLocation = WindowStartupLocation.CenterScreen; w.Show(); }
        }

        public static async Task<bool> Confirm(Window owner, string title, string text, string yes, bool danger = false)
        {
            var w = Make(title, text, out var buttons);
            bool result = false;
            var no = Btn("Cancel", false);
            no.Click += (s, e) => w.Close();
            var go = Btn(yes, !danger);
            if (danger) go.Classes.Add("danger");
            go.Click += (s, e) => { result = true; w.Close(); };
            buttons.Children.Add(no);
            buttons.Children.Add(go);
            await w.ShowDialog(owner);
            return result;
        }
    }
}
