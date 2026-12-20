package com.gathin.tvhome;

/**
 * The look shared by every page a phone opens from a QR code on the TV (wallpaper, standby photos, profile
 * photo): one glass card, a small badge, a title, a dashed place to pick photos, a blue button, a progress bar,
 * and the credit. Each page keeps its own fields and script; only the look comes from here.
 */
final class UploadPageStyle {
    private UploadPageStyle() { }

    static final String CREDIT = "Frangga11";

    static final String CSS =
            "*{box-sizing:border-box;margin:0;padding:0}"
            + "body{background:#0b0f19;color:#f1f5f9;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;"
            + "min-height:100vh;display:flex;flex-direction:column;align-items:center;padding:24px 16px 40px}"
            + ".card{width:100%;max-width:440px;background:rgba(255,255,255,.05);border:1px solid rgba(255,255,255,.12);"
            + "border-radius:28px;padding:26px 20px;box-shadow:0 20px 40px rgba(0,0,0,.6),inset 0 1px 0 rgba(255,255,255,.2);"
            + "text-align:center}"
            + ".badge{display:inline-block;padding:6px 14px;background:rgba(56,189,248,.15);color:#38bdf8;"
            + "border:1px solid rgba(56,189,248,.3);border-radius:9999px;font-size:12px;font-weight:600;letter-spacing:.5px;"
            + "margin-bottom:14px}"
            + "h1{font-size:23px;font-weight:700;margin-bottom:8px;color:#fff}"
            + "p.subtitle{font-size:13.5px;color:#94a3b8;margin-bottom:20px;line-height:1.5}"
            + ".dropzone{display:block;border:2px dashed rgba(255,255,255,.2);border-radius:20px;padding:24px 16px;"
            + "cursor:pointer;background:rgba(0,0,0,.2);margin-bottom:18px}"
            + ".dropzone:active{border-color:#38bdf8;background:rgba(56,189,248,.08)}"
            + ".dropzone-icon{font-size:38px;margin-bottom:8px}"
            + ".dropzone-text{font-size:15px;font-weight:600;color:#e2e8f0;margin-bottom:4px}"
            + ".dropzone-hint{font-size:12px;color:#64748b}"
            + "input[type=file]{display:none}"
            + ".btn-submit{width:100%;background:linear-gradient(135deg,#0ea5e9 0%,#2563eb 100%);color:#fff;border:none;"
            + "border-radius:16px;padding:15px;font-size:15px;font-weight:600;cursor:pointer;"
            + "box-shadow:0 8px 20px rgba(14,165,233,.35)}"
            + ".btn-submit:disabled{opacity:.5;cursor:not-allowed;box-shadow:none}"
            + ".btn-cancel{width:100%;margin-top:10px;background:rgba(255,255,255,.08);color:#cbd5e1;"
            + "border:1px solid rgba(255,255,255,.15);border-radius:16px;padding:12px;font-size:14px;font-weight:600}"
            + ".progress-wrap{width:100%;height:8px;background:rgba(255,255,255,.1);border-radius:9999px;margin-top:16px;"
            + "overflow:hidden}"
            + ".progress-bar{width:0%;height:100%;background:linear-gradient(90deg,#38bdf8,#4ade80);border-radius:9999px;"
            + "transition:width .2s ease}"
            + ".status-msg{margin-top:14px;font-size:13.5px;font-weight:500;color:#cbd5e1;line-height:1.45}"
            + ".note{margin-top:14px;font-size:12px;color:#64748b;line-height:1.5}"
            + ".watermark{margin-top:18px;font-size:13px;font-weight:500;color:#94a3b8;letter-spacing:.3px}"
            + ".watermark strong{color:#38bdf8;font-weight:700}"
            + "footer{margin-top:24px;font-size:12px;color:#475569;text-align:center}";

    /** "Dempo Home • By Frangga11", above the title. */
    static String badge() {
        return "<div class='badge'>Dempo Home • By " + CREDIT + "</div>";
    }

    /** The credit under the button. */
    static String watermark() {
        return "<div class='watermark'>✨ By <strong>" + CREDIT + "</strong></div>";
    }

    /** The page's foot: how the phone reaches the TV. */
    static String footer(String connected) {
        return "<footer><div>" + connected + "</div></footer>";
    }
}
