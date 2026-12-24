import unittest
from unittest.mock import patch
import server


@patch.dict(server.os.environ, {"MDBLIST_API_KEY": "test", "JUSTWATCH_PARTNER_TOKEN": "test"})
class TestFallback(unittest.TestCase):
    def test_combined(self):
        with patch("server.fetch", side_effect=[{"title":"Film","ids":{"tmdb":55}},
                {"full_path":"/in/movie/film","offers":[{"provider_id":8}]}]) as calls:
            status, data = server.route("/v1/movie/tt1234567")
            self.assertEqual(status, 200)
            self.assertIn("/id/55/locale/en_IN", calls.call_args.args[0])
            self.assertEqual(data["justwatch"]["offers"][0]["provider_id"],8)

    def test_independent(self):
        with patch("server.fetch", side_effect=[TimeoutError(), {"full_path":"/in/tv-show/example"}]):
            status, data = server.route("/v1/show/tt1234567/12")
            self.assertEqual(status, 200)
            self.assertIn("justwatch", data)

    def test_mismatch(self):
        with patch("server.fetch", side_effect=[{"title":"Example"},{"imdb_id":"tt9999999"}]):
            status, data = server.route("/v1/movie/tt1234567/12")
            self.assertEqual(status, 200)
            self.assertNotIn("justwatch", data)

    def test_invalid(self):
        self.assertEqual(server.route("/v1/movie/../../")[0],404)

    def test_no_keys(self):
        with patch.dict(server.os.environ, {}, clear=True):
            self.assertEqual(server.route("/v1/show/tt1234567/12")[0],503)
