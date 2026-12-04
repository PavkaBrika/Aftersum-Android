import hashlib
import hmac
import json
import os
import re
from urllib.parse import quote, urlencode

CHECKOUT_URL = "https://auth.robokassa.ru/Merchant/Index.aspx"
PRODUCT = "Отключение рекламы в Aftersum"
ALGORITHMS = {"md5", "sha256", "sha384", "sha512"}


class Robokassa:
    def __init__(self, shop_id, mode, password1, password2, algorithm="sha256"):
        if not re.fullmatch(r"[A-Za-z0-9_.-]+", shop_id):
            raise ValueError("Invalid Robokassa merchant login")
        if mode not in {"test", "live"} or algorithm not in ALGORITHMS:
            raise ValueError("Invalid Robokassa mode or signature algorithm")
        if not password1.strip() or not password2.strip() or password1 == password2:
            raise ValueError("Configure two distinct Robokassa passwords")
        self.shop_id = shop_id
        self.mode = mode
        self._password1 = password1
        self._password2 = password2
        self._algorithm = algorithm

    @classmethod
    def from_env(cls):
        mode = os.environ["ROBOKASSA_MODE"]
        if mode not in {"test", "live"}:
            raise ValueError("ROBOKASSA_MODE must be test or live")
        prefix = f"ROBOKASSA_{mode.upper()}_"
        return cls(
            os.environ["ROBOKASSA_MERCHANT_LOGIN"], mode,
            os.environ[prefix + "PASSWORD1"], os.environ[prefix + "PASSWORD2"],
            os.environ.get("ROBOKASSA_HASH_ALGORITHM", "sha256").lower(),
        )

    def _signature(self, *parts):
        return hashlib.new(self._algorithm, ":".join(parts).encode("utf-8")).hexdigest()

    def checkout_url(self, invoice_id, amount_kopecks):
        rubles, kopecks = divmod(amount_kopecks, 100)
        amount = f"{rubles}.{kopecks:02d}"
        invoice = str(invoice_id)
        receipt = {
            "items": [{
                "name": PRODUCT,
                "quantity": 1,
                "sum": amount_kopecks / 100,
                "payment_method": "full_payment",
                "payment_object": "intellectual_activity",
                "tax": "none",
            }],
        }
        # Robokassa signs the URL-encoded JSON before the query itself is encoded.
        encoded_receipt = quote(json.dumps(receipt, ensure_ascii=False, separators=(",", ":")), safe="")
        params = {
            "MerchantLogin": self.shop_id,
            "OutSum": amount,
            "InvId": invoice,
            "Description": PRODUCT,
            "Culture": "ru",
            "Receipt": encoded_receipt,
            "SignatureValue": self._signature(self.shop_id, amount, invoice, encoded_receipt, self._password1),
        }
        if self.mode == "test":
            params["IsTest"] = 1
        return f"{CHECKOUT_URL}?{urlencode(params)}"

    def verify_result(self, amount, invoice, signature):
        expected = self._signature(amount, invoice, self._password2)
        return bool(re.fullmatch(r"[0-9a-fA-F]+", signature)
                    and hmac.compare_digest(expected, signature.lower()))
