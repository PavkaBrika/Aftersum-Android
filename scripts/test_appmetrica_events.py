import io
import json
import os
import unittest
from unittest.mock import patch
from urllib.parse import parse_qs, urlsplit

import appmetrica_events as events


class EventCountsTest(unittest.TestCase):
    def test_require_all_filters_on_one_event_and_count_repeated_presses(self):
        def row(screen, action, installation):
            return {"event_name": "action_pressed", "installation_id": installation,
                    "event_json": json.dumps({"screen": screen, "action": action, "order_id": "private"})}

        rows = [row("finances", "add_expense", "one"), row("finances", "add_expense", "one"),
                row("finances", "add_expense", "two"), row("finances", "add_income", "three"),
                row("debts", "add_expense", "three")]
        result = events.count_events(rows, ["action_pressed", "entry_saved"],
                                     {"screen": "finances", "action": "add_expense"})
        self.assertEqual(result, {"counts": {"action_pressed": 3, "entry_saved": 0}, "installations": 2})

    def test_missing_parameters_do_not_match_a_filter(self):
        rows = [{"event_name": "onboarding_shown", "installation_id": "one", "event_json": None}]
        self.assertEqual(events.count_events(rows, ["onboarding_shown"], {})["installations"], 1)
        self.assertEqual(events.count_events(rows, ["onboarding_shown"], {"action": "skip"})["installations"], 0)


class LogsApiTest(unittest.TestCase):
    def setUp(self):
        self.enterContext(patch.dict(os.environ, {"APPMETRICA_OAUTH_TOKEN": "dummy-token"}))
        self.keychain = self.enterContext(patch("appmetrica_events.subprocess.run"))
        self.https = self.enterContext(patch("appmetrica_events.http.client.HTTPSConnection"))
        self.sleep = self.enterContext(patch("appmetrica_events.time.sleep"))

    @staticmethod
    def response(status, unavailable="0"):
        response = io.BytesIO(b'{"data":[]}')
        response.status = status
        response.getheader = lambda name, default: unavailable if name == "Shards-Unavailable" else default
        return response

    def test_refresh_only_once_then_poll_identical_test_project_url(self):
        connection = self.https.return_value
        connection.getresponse.side_effect = [self.response(202), self.response(200)]
        requests = []
        connection.request.side_effect = lambda method, path, headers: requests.append((method, path, headers.copy()))
        self.assertEqual(events.fetch_events("start", "end", True), [])
        self.assertEqual(self.https.call_args.args[0], "api.appmetrica.yandex.ru")
        self.keychain.assert_not_called()
        self.sleep.assert_called_once()
        first, second = requests
        self.assertEqual(first[:2], second[:2])
        self.assertEqual(first[0], "GET")
        url = urlsplit(first[1])
        self.assertEqual(url.path, "/logs/v1/export/events.json")
        self.assertEqual(parse_qs(url.query), dict(
            application_id=["6394279"], date_since=["start"], date_until=["end"],
            date_dimension=["default"], fields=["event_name,event_json,installation_id"]))
        self.assertEqual(first[2]["Cache-Control"], "no-cache")
        self.assertEqual(second[2], {"Authorization": "OAuth dummy-token"})

    def test_fail_instead_of_reporting_zero_for_incomplete_or_denied_exports(self):
        for response in [self.response(200, "1"), self.response(302), self.response(401),
                         self.response(403), self.response(429)]:
            with self.subTest(status=response.status), self.assertRaises(RuntimeError):
                self.https.return_value.getresponse.return_value = response
                events.fetch_events("start", "end", False)
        self.sleep.assert_not_called()

    def test_retry_timed_out_download(self):
        connection = self.https.return_value
        connection.getresponse.side_effect = [TimeoutError(), self.response(200)]
        self.assertEqual(events.fetch_events("start", "end", False), [])
        self.sleep.assert_called_once()
        self.assertEqual(connection.request.call_args_list[0], connection.request.call_args_list[1])

    @patch("appmetrica_events.time.monotonic", side_effect=[0, 121])
    def test_stop_waiting_for_export(self, _):
        self.https.return_value.getresponse.return_value = self.response(202)
        with self.assertRaisesRegex(RuntimeError, "202"):
            events.fetch_events("start", "end", False)

    @patch("appmetrica_events.sys.platform", "darwin")
    def test_read_only_the_known_keychain_entry_and_stop_if_unavailable(self):
        del os.environ["APPMETRICA_OAUTH_TOKEN"]
        self.keychain.return_value.returncode = 0
        self.keychain.return_value.stdout = b"keychain-token\n"
        self.assertEqual(events.read_token(), "keychain-token")
        self.assertEqual(self.keychain.call_args.args[0], [
            "/usr/bin/security", "find-generic-password", "-a", "6394279", "-s", "appmetrica-oauth-read", "-w",
        ])
        self.keychain.return_value.returncode = 1
        with self.assertRaisesRegex(RuntimeError, "OAuth"):
            events.fetch_events("start", "end", False)
        self.https.assert_not_called()


if __name__ == "__main__":
    unittest.main()
