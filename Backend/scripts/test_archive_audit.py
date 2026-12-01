import hashlib
import hmac
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock, patch
import archive_audit as archive

class AuditArchiveTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.addCleanup(self.temp.cleanup)
        self.key = b'k' * 32
    def manifest(self, name='page-00000.csv'):
        body = b'eventId,action\r\n1,USER_UPDATED\r\n'
        archive.private_write(self.root / 'page-00000.csv', body)
        m = {'version': 1, 'files': [{'name': name, 'sha256': hashlib.sha256(body).hexdigest()}]}
        m['hmac_sha256'] = hmac.new(self.key, archive.canonical(m), hashlib.sha256).hexdigest()
        archive.private_write(self.root / 'manifest.json', archive.canonical(m))
    def test_signed_archive_and_changed_file(self):
        self.manifest()
        self.assertEqual(archive.verify(self.root, self.key), 1)
        (self.root / 'page-00000.csv').write_bytes(b'changed')
        with self.assertRaises(ValueError): archive.verify(self.root, self.key)
    def test_wrong_key(self):
        self.manifest()
        with self.assertRaises(ValueError): archive.verify(self.root, b'other' * 8)
    def test_path_traversal_even_in_signed_manifest(self):
        self.manifest('../private.csv')
        with self.assertRaises(ValueError): archive.verify(self.root, self.key)
    def test_private_file_does_not_overwrite_or_follow_symlink(self):
        path = self.root / 'existing'
        path.write_bytes(b'original')
        with self.assertRaises(FileExistsError): archive.private_write(path,b'changed')
        self.assertEqual(path.read_bytes(), b'original')
        self.assertEqual((self.root / 'existing').stat().st_size, 8)

    def test_complete_download_is_private_signed_and_blocks_redirects(self):
        cutoff = '2030-01-01T12:00'
        def response(more):
            item = Mock()
            item.__enter__ = Mock(return_value=item)
            item.__exit__ = Mock(return_value=False)
            item.headers = {'Content-Type': 'text/csv', 'X-Export-Until': cutoff, 'X-Export-Has-More': more}
            item.read.return_value = b'eventId,action\r\n1,TEST\r\n'
            return item
        opener = Mock()
        opener.open.side_effect = [response('true'), response('false')]
        output = self.root / 'download'
        with patch('urllib.request.build_opener', return_value=opener) as builder:
            self.assertEqual(archive.archive('https://api.example.test', output, self.key, 'test-token'), 2)
            redirect_handler = builder.call_args.args[0]
            with self.assertRaises(ValueError):
                redirect_handler.redirect_request(None, None, 302, '', {}, 'https://other.example')
        self.assertEqual(archive.verify(output, self.key), 2)
        self.assertEqual(output.stat().st_mode & 0o777, 0o700)
        self.assertEqual((output / 'manifest.json').stat().st_mode & 0o777, 0o600)
        self.assertIn('until=', opener.open.call_args_list[1].args[0].full_url)

if __name__ == '__main__': unittest.main()
