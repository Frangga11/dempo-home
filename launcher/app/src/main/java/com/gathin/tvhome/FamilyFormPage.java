package com.gathin.tvhome;

import android.content.Context;
import android.text.TextUtils;

import org.json.JSONObject;

import java.util.Locale;

/**
 * The phone's page for a family member: name, what they are called at home, man or woman, where and when born, and the words for the birthday
 * card. A gold glow behind one glass card, like the birthday card on the TV. Everything is inline: the page's
 * Content-Security-Policy allows nothing from outside the TV.
 */
final class FamilyFormPage {
    private FamilyFormPage() { }

    private static String t(Context c, int id) {
        return TextUtils.htmlEncode(c.getString(id));
    }

    private static String q(Context c, int id) {
        return JSONObject.quote(c.getString(id));
    }

    private static String v(String s) {
        return s == null ? "" : TextUtils.htmlEncode(s);
    }

    /** @param editing the member being changed, or null for a new one */
    static String html(Context c, String savePath, Family.Member editing) {
        boolean woman = editing != null && editing.isWoman(), wide = editing != null && editing.isWide();
        String date = editing == null || editing.year <= 0 ? ""
                : String.format(Locale.ROOT, "%04d-%02d-%02d", editing.year, editing.month, editing.day);
        String css = UploadPageStyle.CSS
                + "body{background:#07090d;overflow-x:hidden}"
                + ".glow{position:fixed;inset:-30%;z-index:-1;filter:blur(70px);opacity:.7;"
                + "background:radial-gradient(40% 35% at 30% 20%,rgba(227,184,101,.45),transparent 70%),"
                + "radial-gradient(35% 30% at 80% 70%,rgba(56,189,248,.25),transparent 70%)}"
                + ".card{backdrop-filter:blur(22px);-webkit-backdrop-filter:blur(22px);background:rgba(15,23,42,.6);"
                + "border:1px solid rgba(227,184,101,.35);text-align:left}"
                + ".badge{display:table;margin:0 auto 14px}h1,p.subtitle{text-align:center}"
                + "label.f{display:block;font-size:13px;font-weight:600;color:#cbd5e1;margin:14px 0 6px}"
                + "input[type=text],input[type=date],textarea{width:100%;padding:13px 14px;border-radius:14px;"
                + "border:1px solid rgba(255,255,255,.16);background:rgba(0,0,0,.28);color:#fff;font-size:15px;font-family:inherit}"
                + "textarea{min-height:96px;resize:vertical}input:focus,textarea:focus{outline:none;border-color:#e3b865}"
                + ".sex{display:flex;gap:10px}.sex label{flex:1;display:flex;align-items:center;justify-content:center;gap:8px;"
                + "padding:12px;border-radius:14px;border:1px solid rgba(255,255,255,.16);background:rgba(0,0,0,.2);"
                + "font-size:15px;font-weight:600;color:#e2e8f0}"
                + ".sex input{accent-color:#e3b865}.sex label.on{border-color:#e3b865;background:rgba(227,184,101,.14)}"
                + ".sex.k label{padding:12px 6px;font-size:14px;gap:6px}"
                + ".sex small{display:block;font-size:11.5px;font-weight:400;color:#94a3b8;margin-top:2px}"
                // The faded example goes as soon as the field is entered, not at the first letter.
                + "::placeholder{color:rgba(226,232,240,.38);opacity:1}input:focus::placeholder,textarea:focus::placeholder{color:transparent}"
                + ".hint{font-size:12px;color:#64748b;margin-top:6px}"
                + ".btn-submit{margin-top:20px;background:linear-gradient(135deg,#e3b865 0%,#c9893a 100%);color:#1b1408;"
                + "box-shadow:0 8px 20px rgba(227,184,101,.3)}"
                + ".status-msg{text-align:center}.lock{margin-top:14px;font-size:12px;color:#64748b;text-align:center}";
        return "<!doctype html><html lang='" + AppLanguage.getLanguage(c) + "'><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>" + t(c, R.string.family_page_title) + "</title><style>" + css + "</style></head><body>"
                + "<div class='glow'></div><div class='card'>" + UploadPageStyle.badge()
                + "<h1>" + t(c, editing == null ? R.string.family_page_add : R.string.family_page_edit) + "</h1>"
                + "<p class='subtitle'>" + t(c, R.string.family_page_intro) + "</p>"
                + "<label class='f' for='n'>" + t(c, R.string.family_field_name) + "</label>"
                + "<input id='n' type='text' maxlength='" + Family.MAX_NAME + "' value='" + v(editing == null ? null : editing.name)
                + "' placeholder='" + t(c, R.string.family_field_name_hint) + "'>"
                + "<label class='f' for='r'>" + t(c, R.string.family_field_relation) + "</label>"
                + "<input id='r' type='text' maxlength='" + Family.MAX_RELATION + "' value='" + v(editing == null ? null : editing.relation)
                + "' placeholder='" + t(c, R.string.family_field_relation_hint) + "'>"
                + "<div class='hint'>" + t(c, R.string.family_field_relation_note) + "</div>"
                + "<label class='f'>" + t(c, R.string.family_field_group) + "</label><div class='sex k'>"
                + "<label id='lc'><input type='radio' name='k' value='" + Family.CORE + "'" + (wide ? "" : " checked") + "><span>"
                + t(c, R.string.family_group_core) + "<small>" + t(c, R.string.family_group_core_note) + "</small></span></label>"
                + "<label id='lw'><input type='radio' name='k' value='" + Family.WIDE + "'" + (wide ? " checked" : "") + "><span>"
                + t(c, R.string.family_group_wide) + "<small>" + t(c, R.string.family_group_wide_note) + "</small></span></label></div>"
                + "<label class='f'>" + t(c, R.string.family_field_gender) + "</label><div class='sex'>"
                + "<label id='lm'><input type='radio' name='g' value='" + Family.MAN + "'" + (editing != null && !woman ? " checked" : "")
                + ">" + t(c, R.string.family_man) + "</label>"
                + "<label id='lf'><input type='radio' name='g' value='" + Family.WOMAN + "'" + (woman ? " checked" : "")
                + ">" + t(c, R.string.family_woman) + "</label></div>"
                + "<label class='f' for='p'>" + t(c, R.string.family_field_place) + "</label>"
                + "<input id='p' type='text' maxlength='" + Family.MAX_PLACE + "' value='" + v(editing == null ? null : editing.place)
                + "' placeholder='" + t(c, R.string.family_field_place_hint) + "'>"
                + "<label class='f' for='d'>" + t(c, R.string.family_field_date) + "</label>"
                + "<input id='d' type='date' value='" + date + "'>"
                + "<label class='f' for='m'>" + t(c, R.string.family_field_message) + "</label>"
                + "<textarea id='m' maxlength='" + Family.MAX_MESSAGE + "' placeholder='" + t(c, R.string.family_field_message_hint) + "'>"
                + v(editing == null ? null : editing.message) + "</textarea>"
                + "<div class='hint'>" + t(c, R.string.family_field_message_note) + "</div>"
                + "<button class='btn-submit' id='go'>" + t(c, R.string.family_save) + "</button>"
                + "<div class='status-msg' id='s'></div>"
                + "<div class='lock'>🔒 " + t(c, R.string.family_privacy_note) + "</div>"
                + UploadPageStyle.watermark() + "</div>"
                + UploadPageStyle.footer(t(c, R.string.wallpaper_page_connected))
                + "<script>"
                + "const $=i=>document.getElementById(i),s=$('s'),go=$('go');const adding=" + (editing == null) + ";"
                + "const mark=()=>{$('lm').className=document.querySelector('input[value=" + Family.MAN + "]').checked?'on':'';"
                + "$('lf').className=document.querySelector('input[value=" + Family.WOMAN + "]').checked?'on':'';"
                + "const w=document.querySelector('input[value=" + Family.WIDE + "]').checked;"
                + "$('lc').className=w?'':'on';$('lw').className=w?'on':'';};"
                // The group follows what is written, until the person picks one.
                + "let picked=!adding;const core=/\\b(" + Family.CORE_WORDS + ")\\b/i,far=/\\b(" + Family.WIDE_WORDS + ")\\b/i;"
                + "const group=g=>{document.querySelector('input[value='+g+']').checked=true;mark();};"
                + "$('r').oninput=()=>{const x=$('r').value.trim();if(!picked)group(x&&(far.test(x)||!core.test(x))?'"
                + Family.WIDE + "':'" + Family.CORE + "');};"
                + "document.querySelectorAll('input[name=k]').forEach(r=>r.onchange=()=>{picked=true;mark();});"
                + "document.querySelectorAll('input[name=g]').forEach(r=>r.onchange=mark);mark();"
                + "go.onclick=()=>{const g=document.querySelector('input[name=g]:checked');const d=$('d').value.split('-');"
                + "if(!$('n').value.trim()){s.textContent=" + q(c, R.string.family_need_name) + ";return;}"
                + "if(!g){s.textContent=" + q(c, R.string.family_need_gender) + ";return;}"
                + "if(d.length!==3){s.textContent=" + q(c, R.string.family_need_date) + ";return;}"
                + "const body=JSON.stringify({name:$('n').value,relation:$('r').value,group:document.querySelector('input[name=k]:checked').value,gender:g.value,place:$('p').value,message:$('m').value,"
                + "year:+d[0],month:+d[1],day:+d[2]});"
                + "go.disabled=true;s.textContent=" + q(c, R.string.family_saving) + ";"
                + "const r=new XMLHttpRequest();r.open('POST'," + JSONObject.quote(savePath) + ");r.timeout=30000;"
                + "r.setRequestHeader('Content-Type','application/json');"
                + "r.onload=()=>{go.disabled=false;if(r.status===200){s.textContent=" + q(c, R.string.family_saved) + ";"
                + "if(adding){picked=false;group('" + Family.CORE + "');['n','r','p','d','m'].forEach(i=>$(i).value='');document.querySelectorAll('input[name=g]')"
                + ".forEach(x=>x.checked=false);mark();go.textContent=" + q(c, R.string.family_save_another) + ";}}"
                + "else{s.textContent=r.responseText;}};"
                + "r.onerror=r.ontimeout=()=>{go.disabled=false;s.textContent=" + q(c, R.string.family_error_connection) + ";};"
                + "r.send(body);};"
                + "</script></body></html>";
    }
}
