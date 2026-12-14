"""Pruebas aisladas, sin audio de usuarios ni consultas a proveedores."""
import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import numpy as np
from fastapi import HTTPException

_test = tempfile.TemporaryDirectory()
root = Path(_test.name)
with patch.dict(os.environ, ONDA_DATA_DIR=str(root / 'data'), ONDA_MUSIC_DIR=str(root / 'music')):
    from app import db, library
    from app.routes import downloads, spectrum, versions


def setUpModule():
    # Nunca ejecutar init_db sobre una base de datos cargada por otra aplicación.
    if db.DB_PATH.parent != (root / 'data').resolve() or library.MUSIC_DIR != (root / 'music').resolve():
        raise RuntimeError("Entorno de pruebas no aislado")
    db.init_db()


def tearDownModule():
    db.get_conn().close()
    _test.cleanup()


class Playback(unittest.TestCase):
    def test_silence_and_bass(self):
        pcm = np.zeros(spectrum.RATE, dtype='<f4')
        self.assertEqual(spectrum.frames(pcm.tobytes()), bytes(25 * 49))
        pcm[8000:12000] = .5 * np.sin(2 * np.pi * 90 * np.arange(4000) / spectrum.RATE)
        frames = np.frombuffer(spectrum.frames(pcm.tobytes()), dtype='u1').reshape(25, 49)
        self.assertEqual(frames[:8].max(), 0)
        self.assertGreater(frames[9:15, -1].max(), 200)
        self.assertGreater(frames[12, :15].max(), frames[12, 24:48].max())

    def test_pick(self):
        url = 'https://www.youtube.com/watch?v=abcdefghijk'
        row = versions.version('Title (live)', 'Artist', 'YouTube', 219, url, 'Youtube:abcdefghijk')
        def provider(name, q, page):
            if name == 'YouTube':
                return [row, row], True
            raise TimeoutError()

        versions.cached.cache_clear()
        with patch.object(versions, '_search', provider):
            result = versions.versions('Artist Title', 1)
        self.assertEqual(len(result['errors']), 3)
        self.assertTrue(result['more'])
        self.assertEqual([x['kind'] for x in result['items']], ['En directo'])
        self.assertEqual(db.query('SELECT id FROM downloads'), [])
        with self.assertRaises(HTTPException):
            downloads.add(downloads.DownloadIn(input='https://example.org/song', selected=True))
        response = downloads.add(downloads.DownloadIn(input=url, selected=True))
        job = db.query_one('SELECT * FROM downloads WHERE id=?', (response['ids'][0],))
        self.assertEqual(job['kind'], 'track')
        self.assertTrue(json.loads(job['meta'])['selected'])
        with patch.object(downloads.manager, '_attempt') as attempt:
            downloads.manager._download_track(job)
            self.assertEqual(attempt.call_args.args[1], url)

    def test_missing_mount_during_startup(self):
        ident = db.execute("INSERT INTO tracks(title,path) VALUES (?,?)", ('Offline', 'offline.opus'))
        playlist = db.execute("INSERT INTO playlists(name) VALUES (?)", ('Mix',))
        library.add_to_playlist(playlist, ident)
        self.assertEqual(library.scan_library(prune=False)['removed'], 0)
        self.assertIsNotNone(db.query_one('SELECT 1 FROM playlist_tracks WHERE track_id=?', (ident,)))

    def test_same_title(self):
        paths = []
        for i in (1, 2):
            file = root / 'source.opus'
            file.write_bytes(bytes([i]))
            ident = library.add_track(file, {'artist': 'Artist', 'title': 'Title', 'source_id': str(i)}, None)
            row = db.query_one('SELECT path FROM tracks WHERE id=?', (ident,))
            paths.append(library.MUSIC_DIR / row['path'])
        self.assertEqual([p.read_bytes() for p in paths], [bytes([1]), bytes([2])])
