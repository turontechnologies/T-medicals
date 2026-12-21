"""Builds docs/api-contract.html (a standalone page to share) from docs/api-contract.md.

Run from backend/:  python3 scripts/build_contract_page.py docs/api-contract.md docs/api-contract.html
"""
import sys, re, html

def inline(t):
    codes = []
    def keep(m):
        codes.append("<code>" + html.escape(m.group(1)) + "</code>"); return "\x01%d\x01" % (len(codes) - 1)
    x = re.sub(r"`([^`]+)`", keep, t)
    x = html.escape(x, quote=False)
    x = re.sub(r"\[([^\]]+)\]\(([^)\s]+)\)", lambda m: '<a href="%s">%s</a>' % (html.escape(m.group(2)), m.group(1)), x)
    x = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", x)
    x = re.sub(r"(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?![\w*])", r"<em>\1</em>", x)
    return re.sub("\x01(\\d+)\x01", lambda m: codes[int(m.group(1))], x)

def cells(row):
    row = row.strip()
    if row.startswith("|"): row = row[1:]
    if row.endswith("|"): row = row[:-1]
    return [c.strip().replace("\\|", "|") for c in re.split(r"(?<!\\)\|", row)]

def render(md):
    lines = md.split("\n"); i = 0; out = []
    while i < len(lines):
        l = lines[i]
        if l.startswith("```"):
            j = i + 1; buf = []
            while not lines[j].startswith("```"): buf.append(lines[j]); j += 1
            out.append("<pre><code>" + html.escape("\n".join(buf)) + "</code></pre>"); i = j + 1; continue
        m = re.match(r"(#{1,6}) (.*)", l)
        if m:
            n = len(m.group(1)); out.append("<h%d>%s</h%d>" % (n, inline(m.group(2)), n)); i += 1; continue
        if l.strip() == "---": out.append("<hr>"); i += 1; continue
        if l.startswith("|"):
            rows = []
            while i < len(lines) and lines[i].startswith("|"): rows.append(lines[i]); i += 1
            head, body = cells(rows[0]), [cells(r) for r in rows[2:]]
            t = "<table><thead><tr>" + "".join("<th>%s</th>" % inline(c) for c in head) + "</tr></thead><tbody>"
            t += "".join("<tr>" + "".join("<td>%s</td>" % inline(c) for c in r) + "</tr>" for r in body)
            out.append(t + "</tbody></table>"); continue
        if l.startswith("> "):
            buf = []
            while i < len(lines) and lines[i].startswith(">"): buf.append(lines[i][1:].strip()); i += 1
            out.append("<blockquote><p>%s</p></blockquote>" % inline(" ".join(buf))); continue
        m = re.match(r"(\s*)(- |\d+\. )", l)
        if m:
            tag = "ol" if m.group(2)[0].isdigit() else "ul"; items = []
            while i < len(lines) and lines[i].strip():
                mm = re.match(r"(\s*)(- |\d+\. )(.*)", lines[i])
                if mm and not mm.group(1): items.append([mm.group(3)])
                elif mm: items[-1].append("\x00" + mm.group(3))
                else: items[-1].append(lines[i].strip())
                i += 1
            def li(parts):
                head = [x for x in parts if not x.startswith("\x00")]; sub = [x[1:] for x in parts if x.startswith("\x00")]
                return "<li>" + inline(" ".join(head)) + ("<ul>" + "".join("<li>%s</li>" % inline(x) for x in sub) + "</ul>" if sub else "") + "</li>"
            out.append("<%s>%s</%s>" % (tag, "".join(li(x) for x in items), tag)); continue
        if not l.strip(): i += 1; continue
        buf = []
        while i < len(lines) and lines[i].strip() and not re.match(r"(#|```|\||> |- |\d+\. |---)", lines[i]): buf.append(lines[i].strip()); i += 1
        out.append("<p>%s</p>" % inline(" ".join(buf)))
    return "\n".join(out)

src, out = sys.argv[1], sys.argv[2]
md = open(src, encoding="utf-8").read()
EP = r"(GET|POST|PUT|PATCH|DELETE) (/[\w{}/\-.]+)"
built_eps = set()
for h in re.findall(r"^#{2,4} .*· Built.*$", md, re.M):
    built_eps |= {a + " " + b for a, b in re.findall(EP, h)}
all_eps = {a + " " + b.rstrip(".") for a, b in re.findall(EP, md) if b.startswith(("/auth", "/dashboard", "/patients", "/consultations", "/pharmacy", "/lab", "/bills", "/payments", "/transactions", "/finance", "/staff", "/roster", "/settings", "/notifications", "/audit", "/platform"))}
built = len(built_eps); planned = len(all_eps - built_eps)
page = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>T-Medical API contract</title>
<meta name="claude:search" content="The T-Medical REST API contract for the frontend team: every endpoint's method, path, permission, request body, JSON response and error messages. A reference document with a section menu, Built and Planned badges, and copyable JSON examples, similar to an OpenAPI or Swagger reference.">
<link rel="preconnect" href="https://fonts.googleapis.com"><link href="https://fonts.googleapis.com/css2?family=Red+Hat+Display:wght@600;700&family=Red+Hat+Mono&family=Red+Hat+Text:wght@400;500;600&display=swap" rel="stylesheet">
<style>
:root{color-scheme:light dark;--bg:light-dark(#f4f6fb,#070f26);--panel:light-dark(#fff,#0f1a3a);--ink:light-dark(#121a2e,#e8ecf6);--mute:light-dark(#4b5675,#a7b1cc);--line:light-dark(#dfe4ef,#22305a);--band:#0b1f4b;--acc:#e0115f;--ok:light-dark(#0b7a4b,#4fd39a);--code:light-dark(#f1f3f9,#0a1430)}
:root[data-theme=light]{color-scheme:light}:root[data-theme=dark]{color-scheme:dark}
*{box-sizing:border-box;min-width:0}
body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.6 "Red Hat Text",system-ui,sans-serif;overflow-x:clip}
pre,.scroll{overflow-x:auto}code{overflow-wrap:anywhere;font-family:"Red Hat Mono",ui-monospace,monospace;font-size:.9em}
html{scroll-padding-top:72px}
header{background:var(--band);color:#fff}
.wrap{max-width:1240px;margin:0 auto;padding:0 20px}
header .wrap{display:grid;grid-template-columns:minmax(0,1.4fr) minmax(0,1fr);gap:32px;padding-block:44px 40px;align-items:end}
h1,h2,h3,h4{font-family:"Red Hat Display",system-ui,sans-serif;line-height:1.15}
header h1{font-size:clamp(34px,5vw,52px);margin:0 0 12px;line-height:1.05}
header p{margin:0;color:#cfd8ee;max-width:60ch}
.meter{background:#13295e;border-radius:14px;padding:20px}
.meter b{font:700 40px/1 "Red Hat Display";display:block}
.meter .row{display:flex;gap:24px;margin-bottom:14px}.meter small{color:#cfd8ee}
.bar{display:flex;height:14px;border-radius:7px;overflow:hidden;background:#2a3f78}
.bar i{background:var(--acc)}
nav{position:sticky;top:0;z-index:5;background:var(--panel);border-bottom:1px solid var(--line)}
nav .scroll{display:flex;gap:4px;white-space:nowrap;padding:8px 0}
nav a{flex:none;color:var(--mute);text-decoration:none;padding:8px 12px;border-radius:8px;font-size:14px;font-weight:500}
nav a:hover,nav a:focus-visible{background:var(--code);color:var(--ink);outline:2px solid transparent}
nav a:focus-visible{outline:2px solid var(--acc)}
main .wrap{padding-block:28px 80px}
#doc{max-width:980px}
#doc>h1:first-child{display:none}
#doc h2{font-size:30px;margin:56px 0 14px;padding-top:20px;border-top:3px solid var(--band)}
:root[data-theme=dark] #doc h2{border-top-color:var(--acc)}
@media (prefers-color-scheme:dark){:root:not([data-theme=light]) #doc h2{border-top-color:var(--acc)}}
#doc h3{font-size:20px;margin:34px 0 8px}#doc h4{font-size:17px;margin:26px 0 6px}
#doc a{color:var(--acc)}
.tag{display:inline-block;font:600 12px/1 "Red Hat Text";padding:5px 9px;border-radius:999px;margin-left:8px;vertical-align:3px;border:1.5px solid}
.tag.b{color:var(--ok);border-color:var(--ok)}.tag.p{color:var(--mute);border-color:var(--line)}
table{border-collapse:collapse;width:100%;font-size:14.5px;background:var(--panel)}
th,td{border:1px solid var(--line);padding:8px 10px;text-align:left;vertical-align:top}
th{background:var(--code);font-weight:600}
p code,li code,td code{background:var(--code);padding:1px 5px;border-radius:4px}
.pre{position:relative}
pre{background:var(--code);border:1px solid var(--line);border-radius:10px;padding:14px 16px;font-size:13.5px;line-height:1.5}
pre code{font-size:inherit}
.copy{position:absolute;top:8px;right:8px;font:600 13px "Red Hat Text";min-height:34px;padding:6px 12px;border-radius:8px;border:1px solid var(--line);background:var(--panel);color:var(--ink);cursor:pointer}
.copy:focus-visible{outline:2px solid var(--acc)}
blockquote{margin:0;padding:8px 16px;border-left:4px solid var(--acc);background:var(--panel)}
hr{border:0;border-top:1px solid var(--line);margin:32px 0}
@media(max-width:800px){header .wrap{grid-template-columns:minmax(0,1fr)}}
@media(max-width:600px){table{font-size:13px}}
</style></head><body>
<header><div class="wrap"><div><h1>T-Medical API contract</h1>
<p>Every request and response between the T-Medical web app and the API, with paths, permissions, JSON bodies and the exact error messages to show. Build each screen against the shapes below.</p></div>
<div class="meter"><div class="row"><div><b>__B__</b><small>endpoints live now</small></div><div><b>__P__</b><small>planned, shape agreed</small></div></div>
<div class="bar" aria-label="__B__ built of __T__"><i style="width:__PCT__%"></i></div></div></div></header>
<nav aria-label="Sections"><div class="wrap scroll" id="toc"></div></nav>
<main><div class="wrap"><article id="doc">__HTML__</article></div></main>
<script>{
const doc=document.getElementById('doc');
const slug=t=>t.toLowerCase().replace(/<[^>]+>/g,'').replace(/[^\\w\\s-]/g,'').trim().replace(/\\s+/g,'-');
doc.querySelectorAll('h2,h3,h4').forEach(h=>{h.id=slug(h.textContent.replace(/·\\s*(Built|Planned)\\s*$/,''));
 h.innerHTML=h.innerHTML.replace(/·\\s*(Built|Planned)\\s*$/,(m,k)=>'<span class="tag '+(k==='Built'?'b':'p')+'">'+k+'</span>');});
doc.querySelectorAll('table').forEach(t=>{const d=document.createElement('div');d.className='scroll';t.before(d);d.append(t);});
doc.querySelectorAll('pre').forEach(p=>{const w=document.createElement('div');w.className='pre';p.before(w);w.append(p);
 const b=document.createElement('button');b.className='copy';b.type='button';b.textContent='Copy';w.append(b);
 b.addEventListener('click',async()=>{try{await navigator.clipboard.writeText(p.textContent);b.textContent='Copied';}catch(e){b.textContent='Select and copy';}setTimeout(()=>b.textContent='Copy',1500);});});
const toc=document.getElementById('toc');
doc.querySelectorAll('h2').forEach(h=>{if(h.id==='contents')return;const a=document.createElement('a');a.href='#'+h.id;a.textContent=h.textContent.replace(/^\\d+\\.\\s*/,'');toc.append(a);});
if(location.hash){const t=document.getElementById(location.hash.slice(1));if(t)t.scrollIntoView();}
}</script></body></html>"""
total = built + planned
page = (page.replace("__B__", str(built)).replace("__P__", str(planned)).replace("__T__", str(total))
        .replace("__PCT__", str(round(100 * built / total))).replace("__HTML__", render(md)))
open(out, "w", encoding="utf-8").write(page)
print(built, planned, len(page))
