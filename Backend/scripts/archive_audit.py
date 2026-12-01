#!/usr/bin/env python3
"""Export bounded authenticated CSV pages into a private HMAC-signed local archive.

SASPAY keys are not used. AUDIT_API_TOKEN is a short-lived global administrator token;
AUDIT_ARCHIVE_KEY is a base64-encoded random key of at least 32 bytes, held outside the archive.
No source events are deleted. Copy the archive to separately controlled immutable storage.
"""
import argparse
import base64
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
from urllib.parse import urlencode, urlsplit
from urllib.request import Request


def signing_key():
    try:
        key = base64.b64decode(os.environ['AUDIT_ARCHIVE_KEY'], validate=True)
    except (KeyError, ValueError) as error:
        raise ValueError('Set AUDIT_ARCHIVE_KEY to a base64 key of at least 32 bytes') from error
    if len(key) < 32:
        raise ValueError('Archive signing key must contain at least 32 random bytes')
    return key


def canonical(value):
    return json.dumps(value, sort_keys=True, separators=(',', ':')).encode('utf-8')


def private_write(path, data):
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600)
    with os.fdopen(fd, 'wb') as stream:
        stream.write(data)


def verify(directory, key):
    directory = Path(directory)
    manifest_path = directory / 'manifest.json'
    if manifest_path.is_symlink():
        raise ValueError('Symlinks are not accepted')
    manifest = json.loads(manifest_path.read_text())
    signature = manifest.pop('hmac_sha256')
    expected = hmac.new(key, canonical(manifest), hashlib.sha256).hexdigest()
    if not hmac.compare_digest(signature, expected):
        raise ValueError('Invalid archive signature')
    for item in manifest['files']:
        if not re.fullmatch(r'page-[0-9]{5}\.csv', item['name']):
            raise ValueError('Invalid archive filename')
        path = directory / item['name']
        if path.is_symlink() or hashlib.sha256(path.read_bytes()).hexdigest() != item['sha256']:
            raise ValueError('Archive content was changed')
    return len(manifest['files'])


def archive(base_url, directory, key, token, until=None, max_pages=10000):
    url = urlsplit(base_url)
    if url.scheme != 'https' or not url.hostname or url.username or url.password or url.query or url.fragment:
        raise ValueError('Use an HTTPS API base URL without credentials or query parameters')
    if not token or '\n' in token or '\r' in token:
        raise ValueError('Set AUDIT_API_TOKEN to a short-lived global administrator token')
    directory = Path(directory)
    directory.mkdir(mode=0o700, parents=False, exist_ok=False)
    files = []
    complete = False
    # Refuse redirects so that Authorization is never forwarded to another origin.
    from urllib.request import build_opener, HTTPRedirectHandler
    class NoRedirect(HTTPRedirectHandler):
        def redirect_request(self, req, fp, code, msg, headers, newurl):
            raise ValueError('Unexpected API redirect')
    opener = build_opener(NoRedirect())
    for page in range(max_pages):
        params = {'page': page}
        if until:
            params['until'] = until
        request = Request(base_url.rstrip('/') + '/administrative-audit/export?' + urlencode(params),
                          headers={'Authorization': 'Bearer ' + token, 'Accept': 'text/csv'})
        with opener.open(request, timeout=60) as response:
            content_type = response.headers.get('Content-Type', '')
            if not content_type.startswith('text/csv'):
                raise ValueError('Expected an authenticated CSV response')
            cutoff = response.headers.get('X-Export-Until')
            more = response.headers.get('X-Export-Has-More')
            if not cutoff or more not in ('true', 'false') or (until and cutoff != until):
                raise ValueError('Invalid export continuation headers')
            until = cutoff
            data = response.read(10 * 1024 * 1024 + 1)
            if len(data) > 10 * 1024 * 1024:
                raise ValueError('Export page exceeds 10 MiB')
        name = f'page-{page:05d}.csv'
        private_write(directory / name, data)
        files.append({'name': name, 'sha256': hashlib.sha256(data).hexdigest()})
        if more == 'false':
            complete = True
            break
    if not complete:
        raise ValueError('Export limit reached; incomplete directory has no signed manifest')
    manifest = {'version': 1, 'until': until, 'files': files,
                'scope': 'Authenticated paginated export; not a PostgreSQL snapshot'}
    manifest['hmac_sha256'] = hmac.new(key, canonical(manifest), hashlib.sha256).hexdigest()
    private_write(directory / 'manifest.json', canonical(manifest))
    return verify(directory, key)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base-url')
    parser.add_argument('--output', type=Path)
    parser.add_argument('--verify', type=Path)
    parser.add_argument('--until')
    args = parser.parse_args()
    key = signing_key()
    if args.verify:
        count = verify(args.verify, key)
    elif args.base_url and args.output:
        count = archive(args.base_url, args.output, key, os.environ.get('AUDIT_API_TOKEN'), args.until)
    else:
        parser.error('Use --verify, or --base-url and --output')
    print(f'Archive verified: {count} file(s). No source events deleted.')


if __name__ == '__main__':
    try:
        main()
    except Exception as error:
        # URLs, tokens and HTTP response bodies must not be printed on errors.
        raise SystemExit('Audit archive failed: ' + type(error).__name__)
