param([string]$mode = "hit")
# Probe: which window owns the taskbar's centre pixel? Used by e2e to prove that
# fullscreen really covers the Windows taskbar instead of leaving it on top.
Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public class Probe {
  [DllImport("user32.dll")] public static extern IntPtr FindWindow(string cls, string name);
  [DllImport("user32.dll")] public static extern IntPtr WindowFromPoint(POINT p);
  [DllImport("user32.dll")] public static extern IntPtr GetAncestor(IntPtr h, uint flags);
  [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
  [DllImport("user32.dll")] public static extern int GetWindowLong(IntPtr h, int idx);
  [StructLayout(LayoutKind.Sequential)] public struct POINT { public int X; public int Y; }
  [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left; public int Top; public int Right; public int Bottom; }
}
"@
$bar = [Probe]::FindWindow("Shell_TrayWnd", $null)
if ($bar -eq [IntPtr]::Zero) { Write-Output "owner=none pid=0 topmost=False"; exit 0 }
$r = New-Object Probe+RECT
[void][Probe]::GetWindowRect($bar, [ref]$r)
$pt = New-Object Probe+POINT
$pt.X = [int](($r.Left + $r.Right) / 2)
$pt.Y = [int](($r.Top + $r.Bottom) / 2)
$h = [Probe]::GetAncestor([Probe]::WindowFromPoint($pt), 2)
$procId = 0
[void][Probe]::GetWindowThreadProcessId($h, [ref]$procId)
$procName = (Get-Process -Id $procId -ErrorAction SilentlyContinue).ProcessName
if (-not $procName) { $procName = "unknown" }
$ex = [Probe]::GetWindowLong($h, -20)
Write-Output ("owner={0} pid={1} topmost={2}" -f $procName, $procId, (($ex -band 0x8) -ne 0))
