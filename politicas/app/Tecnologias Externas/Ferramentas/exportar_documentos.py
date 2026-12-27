"""Export public policy pages and credit metadata from canonical documents."""
import csv
import html
import json
from pathlib import Path

from markdown_it import MarkdownIt

ROOT = Path(__file__).resolve().parents[4]
APP = ROOT / 'politicas/app'


def main():
    source = (APP / 'POLITICA.md').read_text(encoding='utf-8')
    destination = APP / 'Publicacao/politica-publica'
    destination.mkdir(parents=True, exist_ok=True)
    renderer = MarkdownIt('commonmark', {'html': False})
    for language in ['pt', 'en', 'es']:
        start, end = f'<!-- public:{language}:start -->', f'<!-- public:{language}:end -->'
        if source.count(start) != 1 or source.count(end) != 1:
            raise ValueError(f'Invalid policy block: {language}')
        markdown = source.split(start)[1].split(end)[0].strip()
        title = html.escape(markdown.splitlines()[0].removeprefix('# '))
        body = renderer.render(markdown)
        document = f'''<!doctype html>
<html lang="{language}"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>{title} | BioVision</title>
<style>body{{margin:0;background:#121413;color:#e3e5e1;font:16px/1.6 system-ui,sans-serif}}
main{{max-width:820px;margin:auto;padding:32px 24px}}a{{color:#a8dab5;overflow-wrap:anywhere}}
h1{{font-size:28px}}h2{{font-size:21px;margin-top:32px}}li{{margin:8px 0}}</style>
</head><body><main>{body}</main></body></html>'''
        (destination / f'{language}.html').write_text(document, encoding='utf-8')
    credits = {}
    with (APP / 'Fotos/inventario.csv').open(encoding='utf-8-sig', newline='') as stream:
        for row in csv.DictReader(stream):
            url = row['public_url']
            if url in credits:
                raise ValueError(f'Duplicate image URL: {url}')
            credits[url] = {
                'credit': row['existing_credit'], 'source': row['source_url_candidate'],
                'authorCandidate': row['author_from_source_page'], 'license': row['license_id'],
                'licenseUrl': row['license_url'], 'changes': row['changes'],
                'status': row['status'],
                'identityConfirmed': row['file_identity_confirmed'].lower() in {'true', '1', 'yes'},
            }
    (APP / 'Fotos/creditos-runtime.json').write_text(
        json.dumps(credits, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps({'public_languages': 3, 'credit_entries': len(credits),
                      'deployed': False, 'image_rights_automatically_approved': False}))


if __name__ == '__main__':
    main()
