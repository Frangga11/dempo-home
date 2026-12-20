package com.gathin.tvhome;

import android.content.Context;

import org.json.JSONObject;

/**
 * The phone's page for saving and restoring this TV's settings: a slow aurora behind one glass card, two panels,
 * a preview of the backup before anything is written, a ring while it travels and a check when the TV has it.
 * Everything is inline (the page's Content-Security-Policy allows nothing from outside the TV).
 */
final class SettingsBackupPage {
    private SettingsBackupPage() {}

    private static String q(Context c, int id) {
        return JSONObject.quote(LocaleContext.wrap(c).getString(id));
    }

    private static String t(Context c, int id) {
        return android.text.TextUtils.htmlEncode(LocaleContext.wrap(c).getString(id));
    }

    static String html(Context c, String downloadPath, String restorePath) {
        String css = UploadPageStyle.CSS
                + "body{background:#05070d;overflow-x:hidden}"
                + ".aurora{position:fixed;inset:-30%;z-index:-1;filter:blur(60px);opacity:.75;"
                + "background:radial-gradient(40% 35% at 20% 30%,rgba(56,189,248,.55),transparent 70%),"
                + "radial-gradient(35% 30% at 80% 20%,rgba(167,139,250,.45),transparent 70%),"
                + "radial-gradient(45% 40% at 60% 85%,rgba(74,222,128,.35),transparent 70%);"
                + "animation:drift 18s ease-in-out infinite alternate}"
                + "@keyframes drift{0%{transform:translate3d(-4%,-2%,0) rotate(0)}100%{transform:translate3d(4%,3%,0) rotate(8deg)}}"
                + ".card{backdrop-filter:blur(22px);-webkit-backdrop-filter:blur(22px);background:rgba(15,23,42,.55);"
                + "border:1px solid rgba(255,255,255,.14)}"
                + ".panel{margin-top:16px;text-align:left;padding:18px;border-radius:22px;background:rgba(255,255,255,.04);"
                + "border:1px solid rgba(255,255,255,.1);transition:transform .25s ease,border-color .25s ease}"
                + ".panel:active{transform:scale(.99);border-color:rgba(56,189,248,.5)}"
                + ".panel h2{font-size:16px;font-weight:700;color:#fff;display:flex;align-items:center;gap:10px;margin-bottom:6px}"
                + ".panel p{font-size:13px;color:#94a3b8;line-height:1.5;margin-bottom:14px}"
                + ".orb{width:34px;height:34px;border-radius:12px;display:grid;place-items:center;font-size:17px;"
                + "background:linear-gradient(135deg,rgba(56,189,248,.35),rgba(167,139,250,.35));"
                + "box-shadow:0 0 18px rgba(56,189,248,.35)}"
                + ".btn-ghost{width:100%;background:rgba(255,255,255,.06);color:#e2e8f0;border:1px solid rgba(255,255,255,.16);"
                + "border-radius:16px;padding:14px;font-size:15px;font-weight:600}"
                + ".preview{display:none;margin:12px 0;padding:14px;border-radius:16px;background:rgba(56,189,248,.08);"
                + "border:1px solid rgba(56,189,248,.25);font-size:13px;color:#cbd5e1;line-height:1.6}"
                + ".preview b{color:#fff}"
                + ".ring{display:none;width:64px;height:64px;margin:18px auto 0;border-radius:50%;"
                + "border:4px solid rgba(255,255,255,.12);border-top-color:#38bdf8;animation:spin 1s linear infinite}"
                + "@keyframes spin{to{transform:rotate(360deg)}}"
                + ".done{display:none;width:72px;height:72px;margin:18px auto 0;border-radius:50%;"
                + "background:radial-gradient(circle,rgba(74,222,128,.25),rgba(74,222,128,.05));"
                + "box-shadow:0 0 30px rgba(74,222,128,.45);position:relative;animation:pop .45s ease-out}"
                + ".done:after{content:'';position:absolute;left:26px;top:16px;width:16px;height:30px;"
                + "border:solid #4ade80;border-width:0 5px 5px 0;transform:rotate(45deg)}"
                + "@keyframes pop{0%{transform:scale(.4);opacity:0}100%{transform:scale(1);opacity:1}}"
                + ".lock{margin-top:16px;font-size:12px;color:#64748b;line-height:1.5;text-align:center}";
        return "<!doctype html><html lang='" + AppLanguage.getLanguage(c) + "'><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>" + t(c, R.string.backup_page_title) + "</title><style>" + css + "</style></head><body>"
                + "<div class='aurora'></div>"
                + "<div class='card'>" + UploadPageStyle.badge()
                + "<h1>" + t(c, R.string.backup_heading) + "</h1>"
                + "<p class='subtitle'>" + t(c, R.string.backup_intro) + "</p>"

                + "<div class='panel'><h2><span class='orb'>⤓</span>" + t(c, R.string.backup_save_title) + "</h2>"
                + "<p>" + t(c, R.string.backup_save_desc) + "</p>"
                + "<button class='btn-submit' id='save'>" + t(c, R.string.backup_save_button) + "</button></div>"

                + "<div class='panel'><h2><span class='orb'>⤒</span>" + t(c, R.string.backup_restore_title) + "</h2>"
                + "<p>" + t(c, R.string.backup_restore_desc) + "</p>"
                + "<label class='btn-ghost' for='f' style='display:block;text-align:center'>"
                + t(c, R.string.backup_choose_file) + "</label>"
                + "<input id='f' type='file' accept='application/json,.json'>"
                + "<div class='preview' id='pv'></div>"
                + "<button class='btn-submit' id='go' disabled>" + t(c, R.string.backup_restore_button) + "</button></div>"

                + "<div class='ring' id='ring'></div><div class='done' id='done'></div>"
                + "<div class='status-msg' id='s'></div>"
                + "<div class='lock'>🔒 " + t(c, R.string.backup_privacy_note) + "</div>"
                + UploadPageStyle.watermark() + "</div>"
                + UploadPageStyle.footer(t(c, R.string.wallpaper_page_connected))
                + "<script>"
                + "const $=i=>document.getElementById(i),s=$('s'),f=$('f'),pv=$('pv'),go=$('go'),ring=$('ring'),done=$('done');"
                + "let body=null;"
                + "const say=(m)=>{s.textContent=m;};"
                + "$('save').onclick=()=>{location.href=" + JSONObject.quote(downloadPath) + ";say(" + q(c, R.string.backup_saving) + ");};"
                + "f.onchange=()=>{body=null;go.disabled=true;pv.style.display='none';const x=f.files[0];if(!x)return;"
                + "if(x.size>" + SettingsBackup.MAX_BYTES + "){say(" + q(c, R.string.backup_error_size) + ");return;}"
                + "const r=new FileReader();r.onload=()=>{try{const j=JSON.parse(r.result);"
                + "if(j.format!==" + JSONObject.quote(SettingsBackup.FORMAT) + "||j.app!=='id.dempo.home')throw 0;"
                + "const e=v=>String(v==null?'':v).replace(/[&<>]/g,ch=>({'&':'&amp;','<':'&lt;','>':'&gt;'})[ch]);"
                + "pv.innerHTML='<b>'+e(j.created).replace('T',' ').slice(0,16)+'</b><br>'+e(j.device)+' · Dempo Home '+e(j.appVersion)"
                + "+'<br>'+e(j.settings)+' '+" + q(c, R.string.backup_preview_settings) + "+' · '+e(j.profiles)+' '+" + q(c, R.string.backup_preview_profiles) + ";"
                + "pv.style.display='block';body=r.result;go.disabled=false;say('');}"
                + "catch(_){say(" + q(c, R.string.backup_error_not_backup) + ");}};r.readAsText(x);};"
                + "go.onclick=()=>{if(!body)return;go.disabled=true;ring.style.display='block';say(" + q(c, R.string.backup_restoring) + ");"
                + "const r=new XMLHttpRequest();r.open('POST'," + JSONObject.quote(restorePath) + ");r.timeout=60000;"
                + "r.setRequestHeader('Content-Type','application/json');"
                + "r.onload=()=>{ring.style.display='none';if(r.status===200){done.style.display='block';say(" + q(c, R.string.backup_restored) + ");}"
                + "else{say(r.responseText);go.disabled=r.status===409||r.status===410;}};"
                + "r.onerror=r.ontimeout=()=>{ring.style.display='none';say(" + q(c, R.string.backup_error_connection) + ");go.disabled=false;};"
                + "r.send(body);};"
                + "</script></body></html>";
    }
}
