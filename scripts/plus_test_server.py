"""Local-only fixture for PlusJourneyTest. Run from a venv with payments/requirements.txt."""
from hashlib import sha256
import os
from pathlib import Path
import sqlite3
import sys
import tempfile
import time

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "payments"))
from flask import abort, request
from robokassa import Robokassa
from service import create_app


def main():
    with tempfile.TemporaryDirectory() as directory:
        path = Path(directory) / "fixture.sqlite3"
        gateway = Robokassa("local-plus", "test", "fixture", "result-pass")
        os.environ["AFTERSUM_PLUS_SALES"] = "recurring"
        app = create_app(path, gateway)

        @app.post("/fixture/result")
        def fixture_result():
            # Only a synthetic, already-created invoice can be completed.
            invoice = request.form.get("invoice")
            with sqlite3.connect(path) as db:
                row = db.execute("SELECT amount FROM robokassa_orders WHERE invoice_id=?", (invoice,)).fetchone()
            if not row:
                abort(404)
            amount = f"{row[0] / 100:.2f}"
            signature = sha256(f"{amount}:{invoice}:result-pass".encode()).hexdigest()
            with app.test_client() as client:
                return client.post("/webhooks/robokassa/result", data={
                    "OutSum": amount, "InvId": invoice, "SignatureValue": signature,
                })

        @app.post("/fixture/upcoming")
        def upcoming():
            # Move a synthetic active mandate into the reminder window without
            # changing the clock on the emulator or starting a renewal worker.
            with sqlite3.connect(path) as db:
                changed = db.execute("""
                    UPDATE plus_accounts SET valid_until = ?
                    WHERE parent = ? AND parent = last_paid AND pending IS NULL
                """, (int(time.time()) + 2 * 86400, request.form.get("invoice")))
                if changed.rowcount != 1:
                    abort(409)
            return "ok"

        @app.post("/fixture/recover")
        def fixture_recover():
            # Simulate the customer replacing a lost key and using both slots elsewhere.
            result = app.test_cli_runner().invoke(args=["issue-plus-code", request.form.get("invoice")])
            if result.exit_code:
                abort(500)
            code = result.output.strip()
            with app.test_client() as client:
                for index in ("2", "3"):
                    response = client.post("/v1/plus", headers={
                        "Authorization": "Bearer " + code.replace("-", ""),
                    }, json={
                        "action": "restore",
                        "device": {"hash": index * 64, "model": "Fixture " + index},
                    })
                    if response.json["deviceAccess"]["state"] != "allowed":
                        abort(500)
            return code

        @app.post("/fixture/gift")
        def gift():
            result = app.test_cli_runner().invoke(args=["issue-gift-code"])
            if result.exit_code:
                abort(500)
            return result.output.strip()

        @app.post("/fixture/refund")
        def refund():
            invoice = request.form.get("invoice")
            with sqlite3.connect(path) as db:
                row = db.execute("SELECT amount FROM robokassa_orders WHERE invoice_id=?", (invoice,)).fetchone()
            if not row:
                abort(404)
            result = app.test_cli_runner().invoke(args=[
                "record-confirmed-refund", invoice, "--total-kopecks", str(row[0]), "--reference", "fixture-" + invoice,
            ])
            if result.exit_code:
                abort(500)
            return "OK"

        # No merchant credentials, no timer and no outbound connections.
        app.run(host="127.0.0.1", port=18765, debug=False, use_reloader=False)


if __name__ == "__main__":
    main()
