package com.example.data

/**
 * Generates ready-to-run, zero-mock-data Now Playing bridge agents for:
 * 1. Linux Desktop (MPRIS2 D-Bus via playerctl / python3 gdbus fallback)
 * 2. Windows 10/11 Desktop (WinRT GlobalSystemMediaTransportControlsSessionManager in built-in PowerShell)
 *
 * Served directly by the tablet's LAN HTTP server at:
 * - GET /bridge/linux-mpris.sh
 * - GET /bridge/windows-smtc.ps1
 *
 * Note: Secret Bearer tokens are NEVER embedded into unauthenticated GET script responses;
 * scripts read MATRIX_TOKEN from environment variables cleanly.
 */
object CrossPlatformMediaScripts {

    fun linuxOneLiner(baseUrl: String, authEnabled: Boolean, token: String): String {
        val envPrefix = if (authEnabled && token.isNotBlank()) "MATRIX_TOKEN='$token' " else ""
        return "${envPrefix}curl -fsSL $baseUrl/bridge/linux-mpris.sh | bash"
    }

    fun windowsOneLiner(baseUrl: String, authEnabled: Boolean, token: String): String {
        val envPrefix = if (authEnabled && token.isNotBlank()) "\$env:MATRIX_TOKEN='$token'; " else ""
        return "${envPrefix}irm $baseUrl/bridge/windows-smtc.ps1 | iex"
    }

    fun linuxSystemdSnippet(baseUrl: String, authEnabled: Boolean, token: String): String {
        val tokenLine = if (authEnabled && token.isNotBlank()) "\nEnvironment=\"MATRIX_TOKEN=$token\"" else ""
        return """
            mkdir -p ~/.local/bin ~/.config/systemd/user
            curl -fsSL $baseUrl/bridge/linux-mpris.sh -o ~/.local/bin/matrix-desk-mpris.sh
            chmod +x ~/.local/bin/matrix-desk-mpris.sh
            cat > ~/.config/systemd/user/matrix-desk-mpris.service << 'EOF'
            [Unit]
            Description=Matrix Desk Linux MPRIS Now-Playing Bridge
            After=default.target

            [Service]
            Environment="MATRIX_URL=$baseUrl"$tokenLine
            ExecStart=%h/.local/bin/matrix-desk-mpris.sh
            Restart=always
            RestartSec=3

            [Install]
            WantedBy=default.target
            EOF
            systemctl --user daemon-reload && systemctl --user enable --now matrix-desk-mpris.service
        """.trimIndent()
    }

    fun buildLinuxMprisScript(defaultBaseUrl: String): String = """
#!/usr/bin/env bash
# Matrix Desk — Linux MPRIS2 Now-Playing Real-Time Bridge
# Supports Spotify, Firefox, Chrome/Chromium, VLC, MPV, NetEase, Amberol, Elisa, Rhythmbox, etc.
set -u

MATRIX_URL="${'$'}{MATRIX_URL:-$defaultBaseUrl}"
ENDPOINT="${'$'}{MATRIX_URL%/}/api/v1/media/now-playing"
HOST_LABEL="${'$'}(hostname 2>/dev/null || uname -n)"

if ! command -v playerctl >/dev/null 2>&1; then
  echo "[MatrixDesk] 'playerctl' is required to read Linux MPRIS2 media sessions."
  echo "  Ubuntu/Debian: sudo apt update && sudo apt install -y playerctl python3"
  echo "  Arch Linux:    sudo pacman -S playerctl python3"
  echo "  Fedora:        sudo dnf install -y playerctl python3"
  exit 1
fi

echo "[MatrixDesk] Streaming Linux MPRIS2 Now-Playing -> ${'$'}ENDPOINT (Host: ${'$'}HOST_LABEL)"

while true; do
  RAW_STATUS="${'$'}(playerctl status 2>/dev/null || echo "Stopped")"
  STATUS_LOWER="${'$'}(echo "${'$'}RAW_STATUS" | tr '[:upper:]' '[:lower:]')"

  if [ "${'$'}STATUS_LOWER" = "playing" ] || [ "${'$'}STATUS_LOWER" = "paused" ]; then
    PLAYER_NAME="${'$'}(playerctl -l 2>/dev/null | head -n 1 | cut -d'.' -f1)"
    TITLE="${'$'}(playerctl metadata xesam:title 2>/dev/null || echo "")"
    ARTIST="${'$'}(playerctl metadata xesam:artist 2>/dev/null || echo "")"
    ALBUM="${'$'}(playerctl metadata xesam:album 2>/dev/null || echo "")"
    LEN_US="${'$'}(playerctl metadata mpris:length 2>/dev/null || echo "0")"
    POS_SEC="${'$'}(playerctl position 2>/dev/null || echo "0")"
    VOL_RAW="${'$'}(playerctl volume 2>/dev/null || echo "")"

    PAYLOAD="${'$'}(python3 - "${'$'}HOST_LABEL" "${'$'}{PLAYER_NAME:-MPRIS}" "${'$'}TITLE" "${'$'}ARTIST" "${'$'}ALBUM" "${'$'}STATUS_LOWER" "${'$'}POS_SEC" "${'$'}LEN_US" "${'$'}VOL_RAW" << 'PYEOF'
import json, sys
host, player, title, artist, album, status, pos_s, len_us, vol = sys.argv[1:10]
try:
    pos_ms = int(float(pos_s) * 1000)
except Exception:
    pos_ms = 0
try:
    dur_ms = int(float(len_us) / 1000)
except Exception:
    dur_ms = 0
obj = {
    "platform": "linux",
    "host": host,
    "player": player,
    "title": title,
    "artist": artist,
    "album": album,
    "status": status,
    "positionMs": max(0, pos_ms),
    "durationMs": max(0, dur_ms),
}
try:
    if vol:
        obj["volumePercent"] = max(0, min(100, int(round(float(vol) * 100))))
except Exception:
    pass
print(json.dumps(obj, ensure_ascii=False))
PYEOF
)"
  else
    PAYLOAD="{\"platform\":\"linux\",\"host\":\"${'$'}HOST_LABEL\",\"player\":\"MPRIS\",\"title\":\"\",\"status\":\"stopped\"}"
  fi

  AUTH_ARGS=()
  if [ -n "${'$'}{MATRIX_TOKEN:-}" ]; then
    AUTH_ARGS=(-H "Authorization: Bearer ${'$'}MATRIX_TOKEN")
  fi

  RESP="${'$'}(curl -fsS -m 3 -X POST "${'$'}ENDPOINT" \
    -H "Content-Type: application/json" \
    "${'$'}{AUTH_ARGS[@]}" \
    -d "${'$'}PAYLOAD" 2>/dev/null || echo "")"

  if [ -n "${'$'}RESP" ]; then
    CMD="${'$'}(python3 -c 'import json,sys
try:
    d=json.loads(sys.argv[1])
    print(d.get("pendingCommand") or "")
except Exception:
    print("")' "${'$'}RESP" 2>/dev/null || echo "")"

    case "${'$'}CMD" in
      play_pause) playerctl play-pause 2>/dev/null || true ;;
      play)       playerctl play 2>/dev/null || true ;;
      pause)      playerctl pause 2>/dev/null || true ;;
      next)       playerctl next 2>/dev/null || true ;;
      previous)   playerctl previous 2>/dev/null || true ;;
    esac
  fi

  sleep 1
done
""".trimStart()

    fun buildWindowsSmtcScript(defaultBaseUrl: String): String = """
# Matrix Desk — Windows 10/11 SMTC Now-Playing Real-Time Bridge (Zero Third-Party Dependencies)
# Uses built-in WinRT GlobalSystemMediaTransportControlsSessionManager in Windows PowerShell 5.1+ / pwsh 7+
${'$'}ErrorActionPreference = 'SilentlyContinue'

${'$'}MatrixUrl = if (${'$'}env:MATRIX_URL) { ${'$'}env:MATRIX_URL.TrimEnd('/') } else { '$defaultBaseUrl' }
${'$'}Endpoint  = "${'$'}MatrixUrl/api/v1/media/now-playing"
${'$'}HostLabel = ${'$'}env:COMPUTERNAME

Add-Type -AssemblyName System.Runtime.WindowsRuntime
${'$'}asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    ${'$'}_.Name -eq 'AsTask' -and ${'$'}_.GetParameters().Count -eq 1 -and ${'$'}_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
})[0]

function Await-WinRt(${'$'}WinRtTask, [Type]${'$'}ResultType) {
    ${'$'}asTask = ${'$'}asTaskGeneric.MakeGenericMethod(${'$'}ResultType)
    ${'$'}netTask = ${'$'}asTask.Invoke(${'$'}null, @(${'$'}WinRtTask))
    ${'$'}netTask.Wait(-1) | Out-Null
    return ${'$'}netTask.Result
}

[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime] | Out-Null
${'$'}Manager = Await-WinRt ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])

Write-Host "[MatrixDesk] Streaming Windows SMTC Now-Playing -> ${'$'}Endpoint (Host: ${'$'}HostLabel)" -ForegroundColor Cyan

while (${'$'}true) {
    ${'$'}Session = ${'$'}Manager.GetCurrentSession()
    ${'$'}PayloadObj = ${'$'}null

    if (${'$'}null -ne ${'$'}Session) {
        ${'$'}Props = Await-WinRt (${'$'}Session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
        ${'$'}PlaybackInfo = ${'$'}Session.GetPlaybackInfo()
        ${'$'}Timeline = ${'$'}Session.GetTimelineProperties()

        ${'$'}RawStatus = ${'$'}PlaybackInfo.PlaybackStatus.ToString()
        ${'$'}StatusWire = switch (${'$'}RawStatus) {
            'Playing' { 'playing' }
            'Paused'  { 'paused' }
            default   { 'stopped' }
        }

        ${'$'}AppId = (${'$'}Session.SourceAppUserModelId -replace '\.exe${'$'}', '')
        if (${'$'}AppId -match '([^\\!]+)${'$'}') { ${'$'}AppId = ${'$'}Matches[1] }

        ${'$'}PosMs = [Math]::Max(0, [int64]${'$'}Timeline.Position.TotalMilliseconds)
        ${'$'}DurMs = [Math]::Max(0, [int64]${'$'}Timeline.EndTime.TotalMilliseconds)

        ${'$'}PayloadObj = @{
            platform   = 'windows'
            host       = ${'$'}HostLabel
            player     = if (${'$'}AppId) { ${'$'}AppId } else { 'Windows SMTC' }
            title      = if (${'$'}Props.Title) { ${'$'}Props.Title } else { '' }
            artist     = if (${'$'}Props.Artist) { ${'$'}Props.Artist } else { '' }
            album      = if (${'$'}Props.AlbumTitle) { ${'$'}Props.AlbumTitle } else { '' }
            status     = ${'$'}StatusWire
            positionMs = ${'$'}PosMs
            durationMs = ${'$'}DurMs
        }
    } else {
        ${'$'}PayloadObj = @{
            platform = 'windows'
            host     = ${'$'}HostLabel
            player   = 'Windows SMTC'
            title    = ''
            status   = 'stopped'
        }
    }

    ${'$'}JsonBytes = [System.Text.Encoding]::UTF8.GetBytes((${'$'}PayloadObj | ConvertTo-Json -Compress))
    ${'$'}Headers = @{ 'Content-Type' = 'application/json; charset=utf-8' }
    if (${'$'}env:MATRIX_TOKEN) {
        ${'$'}Headers['Authorization'] = "Bearer ${'$'}(${'$'}env:MATRIX_TOKEN)"
    }

    try {
        ${'$'}Resp = Invoke-RestMethod -Uri ${'$'}Endpoint -Method Post -Headers ${'$'}Headers -Body ${'$'}JsonBytes -TimeoutSec 3
        if (${'$'}null -ne ${'$'}Session -and ${'$'}null -ne ${'$'}Resp -and ${'$'}Resp.pendingCommand) {
            switch (${'$'}Resp.pendingCommand) {
                'play_pause' { Await-WinRt (${'$'}Session.TryTogglePlayPauseAsync()) ([bool]) | Out-Null }
                'play'       { Await-WinRt (${'$'}Session.TryPlayAsync()) ([bool]) | Out-Null }
                'pause'      { Await-WinRt (${'$'}Session.TryPauseAsync()) ([bool]) | Out-Null }
                'next'       { Await-WinRt (${'$'}Session.TrySkipNextAsync()) ([bool]) | Out-Null }
                'previous'   { Await-WinRt (${'$'}Session.TrySkipPreviousAsync()) ([bool]) | Out-Null }
            }
        }
    } catch {
        # Retry silently on transient Wi-Fi hiccups
    }

    Start-Sleep -Seconds 1
}
""".trimStart()
}
