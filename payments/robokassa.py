import hashlib
import http.client
from datetime import datetime, timedelta, timezone
import hmac
import json
import os
import re
from urllib.parse import quote, urlencode
from xml.etree import ElementTree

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

    def _params(self, invoice_id, amount_kopecks, product):
        rubles, kopecks = divmod(amount_kopecks, 100)
        amount = f"{rubles}.{kopecks:02d}"
        invoice = str(invoice_id)
        receipt = {
            "items": [{
                "name": product,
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
            "Description": product,
            "Culture": "ru",
            "Receipt": encoded_receipt,
            "SignatureValue": self._signature(self.shop_id, amount, invoice, encoded_receipt, self._password1),
        }
        if self.mode == "test":
            params["IsTest"] = 1
        return params

    def checkout_url(self, invoice_id, amount_kopecks, *, product=PRODUCT, recurring=False, expires=None):
        params = self._params(invoice_id, amount_kopecks, product)
        if recurring:
            params["Recurring"] = "true"
        if expires is not None:
            moscow = timezone(timedelta(hours=3))
            params["ExpirationDate"] = datetime.fromtimestamp(expires, moscow).strftime("%Y-%m-%dT%H:%M")
        return f"{CHECKOUT_URL}?{urlencode(params)}"

    def renew(self, invoice, parent, amount_kopecks, product):
        params = self._params(invoice, amount_kopecks, product)
        params["InvoiceID"] = params.pop("InvId")
        params["PreviousInvoiceID"] = str(parent)
        # One request only. Never follow a redirect with billing parameters.
        conn = http.client.HTTPSConnection("auth.robokassa.ru", timeout=15)
        try:
            conn.request("POST", "/Merchant/Recurring", body=urlencode(params),
                         headers={"Content-Type": "application/x-www-form-urlencoded"})
            response = conn.getresponse()
            return response.status == 200 and response.read(256).strip() == f"OK{invoice}".encode()
        except (OSError, http.client.HTTPException):
            return False
        finally:
            conn.close()

    def operation_state(self, invoice):
        """Read-only reconciliation of live operations. Never follow redirects or log the URL."""
        if self.mode != "live":
            raise ValueError("OpStateExt is available only in live mode")
        invoice = str(invoice)
        query = urlencode({
            "MerchantLogin": self.shop_id,
            "InvoiceID": invoice,
            "Signature": self._signature(self.shop_id, invoice, self._password2),
        })
        conn = http.client.HTTPSConnection("auth.robokassa.ru", timeout=10)
        try:
            conn.request("GET", "/Merchant/WebService/Service.asmx/OpStateExt?" + query)
            response = conn.getresponse()
            if response.status != 200:
                return None
            raw = response.read(65_537)
            if len(raw) > 65_536 or b"<!" in raw:
                return None
            root = ElementTree.fromstring(raw.decode("utf-8-sig"))
            namespace = "{http://merchant.roboxchange.com/WebService/}"
            if root.tag != namespace + "OperationStateResponse":
                return None
            def code(section):
                fields = root.findall(f"{namespace}{section}/{namespace}Code")
                return fields[0].text if len(fields) == 1 else None
            if code("Result") == "0":
                return code("State")
            return None
        except (OSError, http.client.HTTPException, UnicodeError, ElementTree.ParseError):
            return None
        finally:
            conn.close()

    def verify_result(self, amount, invoice, signature):
        expected = self._signature(amount, invoice, self._password2)
        return bool(re.fullmatch(r"[0-9a-fA-F]+", signature)
                    and hmac.compare_digest(expected, signature.lower()))
