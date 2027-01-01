"""Crea la web de Hogar y Casa Server.

pip install markdown && python3 web/fuente/generar.py <carpeta de salida> [--borrador]
Los textos legales salen de docs/*.md, los mismos archivos que enlazan las apps.
"""
import pathlib, re, shutil, sys
import markdown

here = pathlib.Path(__file__).resolve().parent
docs = here.parent.parent / "docs"
out = pathlib.Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
draft = "--borrador" in sys.argv
PAGES = [  # nombre, idioma, la misma página en el otro idioma, archivo de docs, descripción
    ("index", "es", "en", None, "Hogar y Casa Server, apps de Android para manejar tu casa con Home Assistant."),
    ("privacidad", "es", "privacy", "privacidad.md", "Cómo tratan tus datos Hogar y Casa Server."),
    ("aviso-legal", "es", "legal", "aviso-legal.md", "Condiciones de uso de Hogar y Casa Server."),
    ("en", "en", "index", None, "Hogar and Casa Server, Android apps to control your home with Home Assistant."),
    ("privacy", "en", "privacidad", "privacy.md", "How Hogar and Casa Server handle your data."),
    ("legal", "en", "aviso-legal", "legal-notice.md", "Terms of use of Hogar and Casa Server.")]
NAV = {"es": [("index", "Inicio"), ("privacidad", "Política de privacidad"), ("aviso-legal", "Aviso legal")],
       "en": [("en", "Home"), ("privacy", "Privacy policy"), ("legal", "Legal notice")]}
DRAFT = {"es": "Borrador. Esta página y sus textos legales aún no están publicados.",
         "en": "Draft. This page and its legal texts are not published yet."}
css = (here / "estilo.css").read_text(encoding="utf-8")
obtainium = re.search(r"\((https://apps\.obtainium[^)]*org\.homeruntime[^)]*)\)",
                      (docs / "index.es.md").read_text(encoding="utf-8")).group(1)

for name, lang, other, source, about in PAGES:
    home = NAV[lang][0][0]
    olang, label = ("en", "English") if lang == "es" else ("es", "Español")
    if source is None:
        title = "Hogar y Casa Server" if lang == "es" else "Hogar and Casa Server"
        text = (here / f"{name}.html").read_text(encoding="utf-8").replace("{OBTAINIUM}", obtainium)
        hero, body = text.split("<!-- secciones -->")
        nav = ""
    else:
        text = (docs / source).read_text(encoding="utf-8")
        title, body = re.match(r"# ([^\n]+)\n(.*)", text, re.S).groups()
        # El enlace al otro idioma ya está en la cabecera.
        body = re.sub(r" \[(English|Español)\]\([\w-]+\.md\)", "", body, count=1)
        for page in PAGES:
            if page[3]: body = body.replace(f"]({page[3]})", f"]({page[0]}.html)")
        body = markdown.markdown(body, extensions=["tables", "md_in_html"])
        hero = f"<h1>{title}</h1>"
        nav = "<nav>" + "".join(f'<a href="{p}.html"{" aria-current=page" if p == name else ""}>{t}</a>'
                                for p, t in NAV[lang]) + "</nav>"
    links = "<nav>" + "".join(f'<a href="{p}.html">{t}</a>' for p, t in NAV[lang][1:]) + "</nav>"
    (out / f"{name}.html").write_text(f'''<!DOCTYPE html>
<html lang="{lang}"><head><meta charset="utf-8"><title>{title}</title>
<meta name="claude:search" content="{about}">
<meta name="description" content="{about}"><meta name="viewport" content="width=device-width,initial-scale=1">{'<meta name="robots" content="noindex">' if draft else ''}<link rel="icon" href="img/logo.svg" type="image/svg+xml">
<style>{css}</style></head><body{' class="home"' if source is None else ''}>
{f'<p class="draft">{DRAFT[lang]}</p>' if draft else ''}<header><div><div class="top"><a class="brand" href="{home}.html"><img src="img/logo.svg" alt="" width="40" height="40">Hogar</a><a class="lang" href="{other}.html" lang="{olang}" hreflang="{olang}">{label}</a></div>{nav}{hero}</div></header>
<main>
{body}
</main><footer>{links}<p>Saúl Castellano Pacheco · <a href="mailto:hello@cpsaul.com">hello@cpsaul.com</a></p></footer></body></html>''', encoding="utf-8")
shutil.copytree(here.parent / "img", out / "img", dirs_exist_ok=True)
