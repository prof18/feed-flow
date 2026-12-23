from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import hashlib
import importlib.util
import threading
import unittest
import urllib.error

SCRIPT = Path(__file__).resolve().parents[2] / ".ai/skills/verify-flatpak/scripts/flatpak_vm.py"
spec = importlib.util.spec_from_file_location("flatpak_vm", SCRIPT)
flatpak_vm = importlib.util.module_from_spec(spec)
spec.loader.exec_module(flatpak_vm)


class SourcesCompletionTests(unittest.TestCase):
    """Runs against a local Maven repository; paths it doesn't know answer 404."""

    def setUp(self):
        self.responses = responses = {}

        class Repository(BaseHTTPRequestHandler):
            def do_GET(self):
                queued = responses.get(self.path, [(404, b"")])
                status, body = queued.pop(0) if len(queued) > 1 else queued[0]
                self.send_response(status)
                if status == 429:
                    self.send_header("Retry-After", "0")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def log_message(self, *args):
                pass

        server = ThreadingHTTPServer(("127.0.0.1", 0), Repository)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        self.addCleanup(server.server_close)
        self.addCleanup(server.shutdown)
        self.base = f"http://127.0.0.1:{server.server_port}"

    def pom(self, artifact):
        return {
            "type": "file",
            "url": f"{self.base}/g/{artifact}/1.0/{artifact}-1.0.pom",
            "sha512": "unused",
            "dest": f"./offline-repository/g/{artifact}/1.0",
            "dest-filename": f"{artifact}-1.0.pom",
        }

    def test_rate_limited_jar_is_still_added(self):
        self.responses["/g/lib/1.0/lib-1.0.jar"] = [(429, b""), (200, b"jar bytes")]
        entries = [self.pom("lib"), self.pom("bom-without-jar")]

        flatpak_vm.complete_jars(entries)

        jars = {e["dest-filename"]: e["sha512"] for e in entries if e["dest-filename"].endswith(".jar")}
        self.assertEqual({"lib-1.0.jar": hashlib.sha512(b"jar bytes").hexdigest()}, jars)

    def test_jar_that_cannot_be_checked_stops_generation(self):
        self.responses["/g/lib/1.0/lib-1.0.jar"] = [(500, b"")]

        with self.assertRaises(urllib.error.HTTPError):
            flatpak_vm.complete_jars([self.pom("lib")])

    def test_x64_native_that_cannot_be_checked_stops_generation(self):
        self.responses["/g/native-linux-x64/1.0/native-linux-x64-1.0.pom"] = [(500, b"")]

        with self.assertRaises(urllib.error.HTTPError):
            flatpak_vm.add_x64_natives([self.pom("native-linux-arm64")])


if __name__ == "__main__":
    unittest.main()
