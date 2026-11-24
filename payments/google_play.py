from threading import local
from urllib.parse import quote

PACKAGE = "com.breckneck.debtbook"
PRODUCT = "remove_ads"
PUBLISHER = "https://androidpublisher.googleapis.com/androidpublisher/v3"
SCOPE = "https://www.googleapis.com/auth/androidpublisher"


class PlayUnavailable(Exception):
    pass


class GooglePlay:
    def __init__(self, mode, session=None):
        self.mode = mode
        self.session = session
        self._worker = local()
        if session is None:
            import google.auth

            self.credentials, _ = google.auth.default(scopes=[SCOPE])

    def _session(self):
        if self.session is not None:
            return self.session
        if not hasattr(self._worker, "session"):
            from google.auth.transport.requests import AuthorizedSession

            self._worker.session = AuthorizedSession(self.credentials, refresh_timeout=10)
        return self._worker.session

    def _request(self, method, path, **kwargs):
        from google.auth.exceptions import GoogleAuthError
        import requests

        try:
            response = self._session().request(method, PUBLISHER + path, timeout=10, **kwargs)
            response.raise_for_status()
            return response
        except (requests.RequestException, GoogleAuthError, ValueError) as error:
            raise PlayUnavailable() from error

    def verify_purchase(self, token):
        path = f"/applications/{PACKAGE}/purchases/products/{PRODUCT}/tokens/{quote(token, safe='')}"
        try:
            purchase = self._request("GET", path).json()
        except ValueError as error:
            raise PlayUnavailable() from error
        if not isinstance(purchase, dict):
            raise PlayUnavailable()
        if (purchase.get("productId", PRODUCT) != PRODUCT or purchase.get("purchaseToken", token) != token
                or (purchase.get("purchaseType") == 0) != (self.mode == "test")
                or purchase.get("purchaseType") == 2 or purchase.get("quantity", 1) != 1):
            raise PlayUnavailable()
        state = purchase.get("purchaseState")
        if state == 1:
            return "refunded"
        if state == 2:
            return "pending"
        if state != 0 or purchase.get("consumptionState") != 0:
            raise PlayUnavailable()
        if purchase.get("refundableQuantity") == 0:
            return "refunded"
        acknowledgement = purchase.get("acknowledgementState")
        if acknowledgement == 0:
            self._request("POST", path + ":acknowledge", json={})
        elif acknowledgement != 1:
            raise PlayUnavailable()
        return "owned"
