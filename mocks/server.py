import json
import os
import threading
import time
import urllib.request
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

KIND = os.getenv("BILLER_TYPE", "electroco").lower()
FAULT = os.getenv("FAULT_MODE", "normal").lower()
PORT = int(os.getenv("PORT", "8080"))
CALLBACK_TOKEN = os.getenv("CALLBACK_TOKEN", "local-callback-secret")
TOPUP_FINAL_STATUS = os.getenv("TOPUP_FINAL_STATUS", "success")
TOPUP_STATUS = os.getenv("TOPUP_STATUS", "pending")
PROCESSED_PAYMENTS = []
LOCK = threading.Lock()


class Handler(BaseHTTPRequestHandler):
    def _send(self, payload, status=200, content_type="application/json"):
        if isinstance(payload, bytes):
            final_body = payload
        elif isinstance(payload, str):
            final_body = payload.encode("utf-8")
        else:
            final_body = json.dumps(payload).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(final_body)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")
        self.end_headers()
        self.wfile.write(final_body)

    def do_OPTIONS(self):
        self.send_response(204)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_GET(self):
        if self.path == "/health" or self.path == "/mock/status":
            self._send({
                "biller": KIND,
                "fault_mode": FAULT,
                "topup_final_status": TOPUP_FINAL_STATUS,
                "topup_status": TOPUP_STATUS,
                "processed_count": len(PROCESSED_PAYMENTS),
            })
        elif self.path.startswith("/mock/settlement"):
            lines = ["payment_reference,biller_reference,amount,timestamp,status"]
            with LOCK:
                for p in PROCESSED_PAYMENTS:
                    lines.append(
                        f"{p['payment_reference']},{p['biller_reference']},{p['amount']},{p['timestamp']},{p['status']}"
                    )
            self._send("\n".join(lines) + "\n", content_type="text/csv")
        else:
            self._send({"error": "not found"}, 404)

    def do_POST(self):
        global FAULT, TOPUP_FINAL_STATUS, TOPUP_STATUS
        raw = self.rfile.read(int(self.headers.get("Content-Length", "0")))
        body = raw.decode(errors="replace")

        if self.path == "/mock/fault":
            data = json.loads(body or "{}")
            if "fault_mode" in data:
                FAULT = str(data["fault_mode"]).lower()
            if "topup_final_status" in data:
                TOPUP_FINAL_STATUS = str(data["topup_final_status"]).lower()
            if "topup_status" in data:
                TOPUP_STATUS = str(data["topup_status"]).lower()
            self._send({
                "biller": KIND,
                "fault_mode": FAULT,
                "topup_final_status": TOPUP_FINAL_STATUS,
                "topup_status": TOPUP_STATUS,
            })
            return

        if FAULT == "timeout":
            time.sleep(12)
        if KIND == "aquaco" and FAULT != "timeout":
            time.sleep(float(os.getenv("AQUACO_LATENCY_SECONDS", "3")))
        if KIND == "electroco":
            if self.path.endswith("/inquiries"):
                self._send({"invoice_ref": "E-INV-1001", "amount_pounds": "350.00",
                            "description": "Electricity bill"})
            elif self.path.endswith("/payments"):
                data = json.loads(body or "{}")
                status = "rejected" if FAULT == "reject" else "paid"
                if status == "paid":
                    amount_egp = f"{int(data.get('amount_piasters', 0)) / 100:.2f}"
                    with LOCK:
                        PROCESSED_PAYMENTS.append({
                            "payment_reference": data.get("payment_ref", ""),
                            "biller_reference": data.get("invoice_ref", "E-INV-1001"),
                            "amount": amount_egp,
                            "timestamp": datetime.now(timezone.utc).isoformat(),
                            "status": "PAID",
                        })
                self._send({"status": status, "message": "simulated ElectroCo result"})
            elif self.path.endswith("/payment-status"):
                self._send({"status": "paid", "message": "settled"})
            else:
                self._send({"error": "not found"}, 404)
        elif KIND == "aquaco":
            if FAULT == "reject":
                xml = "<Envelope><Body><errorCode>202</errorCode><status>failed</status></Body></Envelope>"
            elif self.path.endswith("/soap/inquiry"):
                xml = "<Envelope><Body><billReference>A-W-1001</billReference><billAmount>120.00</billAmount></Body></Envelope>"
            else:
                with LOCK:
                    PROCESSED_PAYMENTS.append({
                        "payment_reference": self._extract_xml(body, "paymentReference"),
                        "biller_reference": self._extract_xml(body, "reference") or "A-W-1001",
                        "amount": self._extract_xml(body, "amount") or "120.00",
                        "timestamp": datetime.now(timezone.utc).isoformat(),
                        "status": "PAID",
                    })
                xml = "<Envelope><Body><errorCode>0</errorCode><status>success</status></Body></Envelope>"
            self._send(xml, content_type="text/xml")
        elif KIND == "topupnet":
            if self.path.endswith("/inquiries"):
                data = json.loads(body or "{}")
                amount = data.get("amount", "100.00")
                self._send({"reference": "T-INV-1001", "amount": str(amount), "description": "Mobile top-up"})
            elif self.path.endswith("/payments"):
                data = json.loads(body or "{}")
                callback_url = data.get("callback_url")
                if callback_url:
                    def deliver_callback():
                        time.sleep(float(os.getenv("TOPUP_CALLBACK_DELAY_SECONDS", "60")))
                        callback = json.dumps({"payment_reference": data.get("payment_reference"),
                                               "status": TOPUP_FINAL_STATUS}).encode()
                        attempts = 2 if FAULT == "duplicate_callback" else 1
                        for _ in range(attempts):
                            try:
                                request = urllib.request.Request(callback_url, data=callback,
                                    headers={"Content-Type": "application/json",
                                             "X-PayLink-Callback-Token": CALLBACK_TOKEN}, method="POST")
                                urllib.request.urlopen(request, timeout=3).read()
                            except Exception as error:
                                print("callback delivery failed: %s" % error, flush=True)
                    threading.Thread(target=deliver_callback, daemon=True).start()
                if TOPUP_FINAL_STATUS == "success":
                    with LOCK:
                        PROCESSED_PAYMENTS.append({
                            "payment_reference": data.get("payment_reference", ""),
                            "biller_reference": "T-INV-1001",
                            "amount": str(data.get("amount", "100.00")),
                            "timestamp": datetime.now(timezone.utc).isoformat(),
                            "status": "PAID",
                        })
                self._send({"status": "accepted", "message": "callback pending"})
            elif self.path.endswith("/payment-status"):
                self._send({"status": TOPUP_STATUS})
            else:
                self._send({"error": "not found"}, 404)
        else:
            self._send({"error": "unknown mock biller"}, 404)

    @staticmethod
    def _extract_xml(xml_text, tag):
        start_tag = f"<{tag}>"
        end_tag = f"</{tag}>"
        start = xml_text.find(start_tag)
        if start == -1:
            return ""
        start += len(start_tag)
        end = xml_text.find(end_tag, start)
        if end == -1:
            return ""
        return xml_text[start:end].strip()

    def log_message(self, fmt, *args):
        print("[%s] %s" % (KIND, fmt % args), flush=True)


ThreadingHTTPServer.request_queue_size = 512
ThreadingHTTPServer.daemon_threads = True
ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
