from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock

import requests

from google_play import GooglePlay, PACKAGE, PRODUCT
from robokassa import Robokassa
from service import create_app


class PlayPaymentsTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.session = Mock()
        self.google_play = GooglePlay("test", self.session)
        gateway = Robokassa("fixture", "test", "checkout-password", "notification-password")
        path = Path(directory.name, "orders.sqlite3")
        self.app = create_app(path, gateway, self.google_play)
        self.client = self.app.test_client()
        self.path = f"/applications/{PACKAGE}/purchases/products/{PRODUCT}/tokens/test-token"
        self.fixture = {
            "productId": PRODUCT,
            "purchaseToken": "test-token",
            "purchaseType": 0,
            "purchaseState": 0,
            "acknowledgementState": 1,
            "consumptionState": 0,
            "quantity": 1,
            "refundableQuantity": 1,
        }

    def status(self, **changes):
        self.session.request.reset_mock()
        self.session.request.return_value.json.return_value = self.fixture | changes
        return self.client.post("/v1/play/remove-ads", json={"token": "test-token"})

    def test_valid_paid_purchase_is_acknowledged_only_when_needed(self):
        self.assertEqual(self.client.get("/v1/play/remove-ads").json, {"enabled": True, "mode": "test"})
        self.assertEqual(self.status(acknowledgementState=0).json, {"state": "owned", "mode": "test"})
        self.assertEqual([call.args[0] for call in self.session.request.call_args_list], ["GET", "POST"])
        self.assertTrue(self.session.request.call_args_list[0].args[1].endswith(self.path))
        self.assertTrue(self.session.request.call_args_list[1].args[1].endswith(self.path + ":acknowledge"))
        self.assertEqual(self.status().json["state"], "owned")
        self.session.request.assert_called_once()

    def test_pending_or_refunded_purchase_never_acknowledged(self):
        for changes, state in [
            ({"purchaseState": 2}, "pending"),
            ({"purchaseState": 1}, "refunded"),
            ({"refundableQuantity": 0}, "refunded"),
        ]:
            with self.subTest(changes=changes):
                self.assertEqual(self.status(acknowledgementState=0, **changes).json["state"], state)
                self.session.request.assert_called_once()

    def test_mismatched_or_consumed_purchase_is_not_granted(self):
        for changes in [
            {"productId": "other"}, {"purchaseToken": "wrong"}, {"purchaseType": None},
            {"quantity": 2}, {"consumptionState": 1}, {"purchaseState": 5},
        ]:
            with self.subTest(changes=changes):
                self.assertEqual(self.status(**changes).status_code, 503)
                self.session.request.assert_called_once()
        self.google_play.mode = "live"
        self.assertEqual(self.status().status_code, 503)
        self.assertEqual(self.status(purchaseType=None).json["state"], "owned")

    def test_network_error_and_invalid_input_preserve_uncertainty(self):
        self.assertEqual(self.client.post("/v1/play/remove-ads", json={"token": ""}).status_code, 400)
        self.session.request.assert_not_called()
        self.session.request.side_effect = requests.Timeout("private-token")
        response = self.status()
        self.assertEqual(response.status_code, 503)
        self.assertNotIn("private-token", response.text)
