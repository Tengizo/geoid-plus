"""Stands in for my.gov.ge: hands out signing requests and stores what the app sends back. Usage: server.py DIR PORT"""
import hashlib, http.server, json, ssl, sys
d, port = sys.argv[1], int(sys.argv[2]); base = f"https://localhost:{port}"
DOC = {"dataType": "document", "docType": "pdf", "dataUrl": base + "/doc.pdf", "keyId": "sign", "language": "ka",
       "description": "განცხადება საცხოვრებელი ადგილის რეგისტრაციაზე"}
REQ = {"/doc": DOC, "/evil": {**DOC, "dataUrl": f"https://127.0.0.1:{port}/doc.pdf"},
       "/auth": {"dataType": "hash", "hash": hashlib.sha256(b"challenge").hexdigest(), "keyId": "auth", "language": "ka",
                 "signatureProfile": "B", "description": "my.gov.ge-ზე შესვლა"},
       "/hash": {"dataType": "hash", "hash": hashlib.sha256(b"x").hexdigest(), "keyId": "sign", "language": "ka", "signatureProfile": "B"}}
class H(http.server.BaseHTTPRequestHandler):
    def reply(self, body, kind):
        self.send_response(200); self.send_header("Content-Type", kind); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)
    def do_GET(self):
        p = self.path.split("?")[0]
        if p == "/doc.pdf": self.reply(open(d + "/ხელშეკრულება 2026.pdf", "rb").read(), "application/pdf")
        elif p in REQ: self.reply(json.dumps({**REQ[p], "submitUrl": f"{base}/submit{p}"}).encode(), "application/json")
        else: self.send_error(404)
    def do_POST(self):
        n = self.headers.get("Content-Length")
        if n: body = self.rfile.read(int(n))
        else:
            body = b""
            while (size := int(self.rfile.readline(), 16)): body += self.rfile.read(size); self.rfile.readline()
        open(d + "/received" + self.path.replace("/", "_"), "wb").write(body); self.reply(b"ok", "text/plain")
s = http.server.ThreadingHTTPServer(("127.0.0.1", port), H)
c = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); c.load_cert_chain(d + "/leaf.crt", d + "/leaf.key"); s.socket = c.wrap_socket(s.socket, server_side=True); s.serve_forever()
