"""Read-only binary checks and generated dependency/notice evidence."""
import argparse
import csv
import hashlib
import io
import json
import re
import struct
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

import requests

ROOT = Path(__file__).resolve().parents[4]
APP = ROOT / 'politicas/app'
CACHE = Path.home() / '.gradle/caches/modules-2/files-2.1'


def sha(data):
    return hashlib.sha256(data).hexdigest()


def notices(components):
    destination = APP / 'Tecnologias Externas/licencas'
    destination.mkdir(parents=True, exist_ok=True)
    records, licenses = [], []
    for component in components:
        group, artifact, version = (component[k] for k in ['group', 'artifact', 'version'])
        coordinate = f'{group}:{artifact}:{version}'
        cache = CACHE / group / artifact / version
        found = set()
        for pom in cache.rglob('*.pom'):
            root = ET.parse(pom).getroot()
            namespace = {'p': 'http://maven.apache.org/POM/4.0.0'}
            found.update((item.findtext('p:name', '', namespace), item.findtext('p:url', '', namespace))
                         for item in root.findall('p:licenses/p:license', namespace))
        licenses.append({**component, 'declared_licenses': [{'name': n, 'url': u} for n, u in sorted(found)],
                         'status': 'metadata_only' if found else 'manual_verification_required'})
        for archive_path in sorted(cache.rglob('*')):
            if archive_path.suffix not in {'.jar', '.aar'}:
                continue
            if archive_path.name.endswith(('-sources.jar', '-javadoc.jar')):
                continue
            with zipfile.ZipFile(archive_path) as archive:
                containers = [(str(archive_path.name), archive)]
                nested = None
                if archive_path.suffix == '.aar' and 'classes.jar' in archive.namelist():
                    nested = zipfile.ZipFile(io.BytesIO(archive.read('classes.jar')))
                    containers.append((archive_path.name + '!classes.jar', nested))
                try:
                    for archive_name, container in containers:
                        for name in container.namelist():
                            if name.endswith('/') or not re.search(r'(^|/)(LICENSE|NOTICE|COPYING|COPYRIGHT)([._-]|$)', name, re.I):
                                continue
                            if Path(name).suffix.lower() in {'.kt', '.java', '.class', '.html'}:
                                continue
                            data = container.read(name)
                            try:
                                text = data.decode('utf-8')
                            except UnicodeDecodeError:
                                continue
                            if not text.strip():
                                continue
                            filename = 'artefato-' + sha((coordinate + archive_name + name).encode())[:20] + '.txt'
                            (destination / filename).write_bytes(data)
                            records.append({'file': filename, 'component': coordinate, 'source': archive_name + '!' + name,
                                            'sha256': sha(data), 'scope': 'notice_from_resolved_runtime_artifact'})
                finally:
                    if nested:
                        nested.close()
    (APP / 'Tecnologias Externas/runtime-licencas.json').write_text(
        json.dumps(licenses, ensure_ascii=False, indent=2), encoding='utf-8')
    current = {row['file'] for row in records}
    for obsolete in destination.glob('artefato-*.txt'):
        if obsolete.name not in current and obsolete.resolve().parent == destination.resolve():
            obsolete.unlink()
    return records


def fetch_license_snapshots(components):
    destination = APP / 'Tecnologias Externas/licencas'
    ort = next(row['version'] for row in components if row['group'] == 'com.microsoft.onnxruntime')
    okio = next(row['version'] for row in components if row['group'] == 'com.squareup.okio')
    sources = {
        f'ONNX-Runtime-{ort}-LICENSE.txt': f'https://raw.githubusercontent.com/microsoft/onnxruntime/v{ort}/LICENSE',
        f'ONNX-Runtime-{ort}-ThirdPartyNotices.txt': f'https://raw.githubusercontent.com/microsoft/onnxruntime/v{ort}/ThirdPartyNotices.txt',
        'Ultralytics-LICENSE.txt': 'https://raw.githubusercontent.com/ultralytics/ultralytics/main/LICENSE',
        'BirdNET-Analyzer-LICENSE.txt': 'https://raw.githubusercontent.com/birdnet-team/BirdNET-Analyzer/main/LICENSE',
        'CC-BY-NC-SA-4.0.txt': 'https://creativecommons.org/licenses/by-nc-sa/4.0/legalcode.txt',
        'JTransforms-LICENSE.txt': 'https://raw.githubusercontent.com/wendykierp/JTransforms/master/LICENSE',
        'Markwon-4.6.2-LICENSE.txt': 'https://raw.githubusercontent.com/noties/Markwon/v4.6.2/LICENSE',
        'Coil-2.6.0-LICENSE.txt': 'https://raw.githubusercontent.com/coil-kt/coil/2.6.0/LICENSE.txt',
        'Gson-2.11.0-LICENSE.txt': 'https://raw.githubusercontent.com/google/gson/gson-parent-2.11.0/LICENSE',
        'LiteRT-LICENSE.txt': 'https://raw.githubusercontent.com/google-ai-edge/LiteRT/main/LICENSE',
        'JLargeArrays-LICENSE.txt': 'https://gitlab.com/visnow.org/JLargeArrays/-/raw/JLargeArrays-1.7/LICENSE',
        'OkHttp-4.12.0-LICENSE.txt': 'https://raw.githubusercontent.com/square/okhttp/parent-4.12.0/LICENSE.txt',
        f'Okio-{okio}-LICENSE.txt': f'https://raw.githubusercontent.com/square/okio/parent-{okio}/LICENSE.txt',
    }
    records = []
    for filename, url in sources.items():
        row = {'file': filename, 'source': url, 'checked_at': '2026-10-02', 'scope': 'upstream_license_snapshot', 'status': ''}
        try:
            response = requests.get(url, timeout=(8, 20))
            response.raise_for_status()
            if '<html' in response.text[:500].lower() or len(response.content) < 200:
                raise ValueError('Response is not a usable full license text.')
            (destination / filename).write_bytes(response.content)
            row.update(status='retrieved_not_a_project_license', sha256=sha(response.content))
        except (requests.RequestException, ValueError) as exc:
            row.update(status='retrieval_failed', error=str(exc)[:200])
        records.append(row)
    return records


def native_check(apk, csv_name='bibliotecas_nativas.csv'):
    rows = []
    prefix = 'base/lib/' if apk.suffix == '.aab' else 'lib/'
    with apk.open('rb') as stream, zipfile.ZipFile(apk) as archive:
        for info in archive.infolist():
            if not info.filename.startswith((prefix + 'arm64-v8a/', prefix + 'x86_64/')) or not info.filename.endswith('.so'):
                continue
            data = archive.read(info)
            if data[:4] != b'\x7fELF' or data[4] != 2:
                raise ValueError(f'Unexpected 64-bit ELF: {info.filename}')
            endian = '<' if data[5] == 1 else '>'
            phoff = struct.unpack_from(endian + 'Q', data, 32)[0]
            entsize, number = struct.unpack_from(endian + 'HH', data, 54)
            alignments = []
            congruent = True
            for index in range(number):
                start = phoff + index * entsize
                if struct.unpack_from(endian + 'I', data, start)[0] != 1:
                    continue
                offset, vaddr = struct.unpack_from(endian + 'QQ', data, start + 8)
                alignment = struct.unpack_from(endian + 'Q', data, start + 48)[0]
                alignments.append(alignment)
                congruent = congruent and offset % 16384 == vaddr % 16384
            stream.seek(info.header_offset + 26)
            filename_length, extra_length = struct.unpack('<HH', stream.read(4))
            data_offset = info.header_offset + 30 + filename_length + extra_length
            elf_aligned = bool(alignments) and min(alignments) >= 16384 and congruent
            zip_aligned = apk.suffix == '.aab' or info.compress_type != zipfile.ZIP_STORED or data_offset % 16384 == 0
            rows.append({'file': info.filename, 'sha256': sha(data), 'elf_load_alignments': '|'.join(map(str, alignments)),
                         'elf_16kb_aligned': elf_aligned, 'zip_16kb_aligned_if_uncompressed':
                         'not_applicable_to_aab' if apk.suffix == '.aab' else zip_aligned,
                         'status': 'alignment_checks_pass_runtime_not_tested' if elf_aligned and zip_aligned else 'alignment_issue'})
    if rows:
        with (APP / 'Publicacao' / csv_name).open('w', encoding='utf-8-sig', newline='') as stream:
            writer = csv.DictWriter(stream, fieldnames=list(rows[0]))
            writer.writeheader()
            writer.writerows(rows)
    return {'apk': str(apk), 'native_64bit_libraries': len(rows),
            'alignment_issues': sum(row['status'] == 'alignment_issue' for row in rows),
            'runtime_on_16kb_device_tested': False}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--build-dir', default=str(ROOT / 'mobile/android/app/build-notifications'))
    parser.add_argument('--fetch-licenses', action='store_true')
    parser.add_argument('--instrumentation-report', type=Path)
    options = parser.parse_args()
    build = Path(options.build_dir)
    runtime = build / 'policy-audit/runtime-components.json'
    components = json.loads(runtime.read_text(encoding='utf-8'))
    (APP / 'Tecnologias Externas/runtime-componentes.json').write_bytes(runtime.read_bytes())
    records = notices(components)
    declarations_file = build / 'policy-audit/declarations.json'
    if declarations_file.is_file():
        declarations = json.loads(declarations_file.read_text(encoding='utf-8'))
        metadata = json.loads((APP / 'Tecnologias Externas/runtime-licencas.json').read_text(encoding='utf-8'))
        rows = []
        for declaration in declarations:
            match = next((item for item in metadata if item['group'] == declaration['group']
                          and item['artifact'] == declaration['artifact']), None)
            rows.append({**declaration, 'licenses_from_resolved_release_metadata':
                         json.dumps(match['declared_licenses']) if match else '',
                         'status': 'metadata_only_not_distribution_clearance'})
        with (APP / 'Tecnologias Externas/dependencias_android.csv').open('w', encoding='utf-8-sig', newline='') as stream:
            writer = csv.DictWriter(stream, fieldnames=list(rows[0]))
            writer.writeheader()
            writer.writerows(rows)
    if options.fetch_licenses:
        records.extend(fetch_license_snapshots(components))
    else:
        previous_index = APP / 'Tecnologias Externas/licencas/fontes.json'
        if previous_index.is_file():
            previous = json.loads(previous_index.read_text(encoding='utf-8'))
            for row in previous:
                if row.get('scope') != 'upstream_license_snapshot':
                    continue
                filename = row.get('file', '')
                candidate = previous_index.parent / filename
                if (candidate.resolve().parent == previous_index.parent.resolve()
                        and candidate.is_file() and row.get('sha256') == sha(candidate.read_bytes())):
                    records.append(row)
    (APP / 'Tecnologias Externas/licencas/fontes.json').write_text(
        json.dumps(records, ensure_ascii=False, indent=2), encoding='utf-8')
    summary = native_check(build / 'outputs/apk/debug/app-debug.apk')
    bundle = build / 'outputs/bundle/release/app-release.aab'
    if bundle.is_file():
        bundle_check = native_check(bundle, 'bibliotecas_nativas_aab.csv')
        with zipfile.ZipFile(bundle) as archive:
            signatures = [name for name in archive.namelist() if name.startswith('META-INF/')
                          and name.upper().endswith(('.RSA', '.DSA', '.EC'))]
        summary.update(aab_64bit_libraries=bundle_check['native_64bit_libraries'],
                       aab_elf_alignment_issues=bundle_check['alignment_issues'],
                       aab_signature_block_present=bool(signatures))
    if options.instrumentation_report:
        evidence = options.instrumentation_report.read_bytes()
        report = evidence.decode('utf-8-sig')
        count = re.search(r'^OK \((\d+) tests\)', report, re.M)
        if not count or 'memoryPageSize=16384' not in report or 'requestedPageSizeAndCameraNativeLibraryLoad' not in report or re.search(
                r'INSTRUMENTATION_STATUS_CODE: -[234]', report):
            raise ValueError('Instrumentation evidence is incomplete, failed or contains skipped tests.')
        summary.update(runtime_on_16kb_device_tested=True,
                       instrumentation_tests=int(count.group(1)),
                       instrumentation_report_sha256=sha(evidence),
                       device_test_scope='Emulator smoke tests; not wildlife accuracy or all physical devices')
    summary.update(runtime_components=len(components),
                   runtime_configuration='releaseRuntimeClasspath', native_binary_variant='debug',
                   original_runtime_notices=sum(row['scope'] == 'notice_from_resolved_runtime_artifact' for row in records),
                   upstream_license_snapshots=sum(row.get('status') == 'retrieved_not_a_project_license' for row in records),
                   own_license_decided=False, ready_to_publish=False)
    (APP / 'Publicacao/auditoria_runtime.json').write_text(json.dumps(summary, indent=2), encoding='utf-8')
    print(json.dumps(summary))


if __name__ == '__main__':
    main()
