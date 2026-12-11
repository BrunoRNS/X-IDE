# Isolated Worker

The `submit` module runs untrusted student code outside the main server. It connects
outbound to the main server at `wss://<host>:8443/ws/submit`; it never listens on a port.
The main server forwards `/test`, `/submit`, `/debug` and `/sandbox/status` to the worker
over that link and relays the JSON replies.

`SUBMIT_ROLES` selects the routes the worker registers at startup: `all` for the combined
classroom worker, or `test`, `debug`, `submit` (or a comma-separated subset) to expose only
those features. `/develop/ping` and `/sandbox/status` are always available.

Key rules:

- requests may carry their own `timeoutMs` and `memoryMb`; omitted timeouts use a
  language-specific worker default, while server-supplied exercise and subtask limits take
  precedence;
- `/test` and `/submit` apply minimum address-space limits when a requested `memoryMb` is
  lower: 128 MB for Python, 512 MB for C/C++/C#/Rust, 1024 MB for Java/JavaScript/Groovy/Go,
  and 2560 MB for Kotlin. These are virtual-address limits, not resident-memory reservations;
  Node.js needs address space for V8's code range, while Kotlin's script compiler maps its
  compiler JARs and needs the larger allowance under `RLIMIT_AS`;
- every message on the wire is JSON (`SocketMessage` with `route`, `payload` and an optional
  `requestId`); the server generates the id and the worker echoes it, so concurrent calls
  on the same route cannot be confused;
- `/test` and `/submit` run synchronously on one FIFO queue and answer once;
- `/debug` acknowledges immediately and streams `/debug/event` frames;
- standard input is delivered once and closed (EOF);
- the desktop editor's console is a whole-input block: Enter inserts a line break, Test and
  Debug send the complete text once, and `/submit` sends only the selected problem's id
  (the server builds the subtasks from the stored solutions) instead of the console input;
- debug events carry a server-generated `requestId` and are delivered only to the student
  that started the session; `/debug/control` checks the same ownership;
- the worker accepts a single main-server address, captured at startup. To change it, update
  **both** `SUBMIT_SERVER_URL` (the real target) and `SUBMIT_SERVER_IP` (the pin and the
  firewall destination), then restart the submit JAR;
- while the server JVM is running, it accepts a worker only from the first address that
  completed the ping/pong handshake. Restarting the server JVM is required to change it;
- the worker handshake requires `SUBMIT_WORKER_TOKEN`. Student credentials never reach the
  worker: the server authenticates the student and forwards only execution payloads.

All student-facing routes below are protected: connect to `/ws/socket`, send `/auth/login`,
then send the execution request on the same session. The worker's own handshake is internal
and does not involve the student.

The Java source is always written as `Main.java`. Kotlin uses SIMPLE-IDE's script
execution: the default file is `main.kt`, top-level statements run directly, and `.kts`
file names are also accepted.

## `/test`

Compiles once (if needed), runs once with the complete input, and returns the merged
stdout/stderr when the program ends or the timeout expires.

If `timeoutMs` is omitted, the worker scales `SUBMIT_DEFAULT_TIMEOUT_MS` by language:
C/C++/Go/Rust use 1×, Java/C#/JavaScript/Python use 2×, Groovy uses 3× and Kotlin uses
4×. The default base is 5000 ms; the configured maximum still caps the result.

Request payload:

```json
{
  "language": "python3",
  "fileName": "main.py",
  "code": "a, b = map(int, input().split())\nprint(a + b)\n",
  "input": "1 2\n",
  "timeoutMs": 2000,
  "memoryMb": 128
}
```

Success:

```json
{ "output": "3\n", "time": 0.042, "timeout": false }
```

In the Docker worker, `time` is user CPU time in seconds; compilation, waiting and system
CPU time are excluded. The timeout remains a wall-clock limit.

Timeout (`time` is `null` and the partial output is returned):

```json
{ "output": "parcial...", "time": null, "timeout": true }
```

Compilation error (`compileError` appears only in this case):

```json
{ "output": "main.cpp:3: error: ...", "time": null, "timeout": false, "compileError": true }
```

## `/submit`

Compiles once and runs every case of every subtask in a new process. A case passes only
when it exits with code `0` within the subtask's remaining execution budget and the
normalized output equals `expectedOutput`. Each subtask gets its own budget, shared across
its cases and started by the worker after compilation; network transit, queueing, and
other subtasks do not consume it. A subtask passes when all its cases pass; `passed` is
the AND of all subtasks. The response includes a `verdict` and per-subtask `subtaskResults`
with the first failing case and a diagnostic (`WRONG_ANSWER`, `TIME_LIMIT_EXCEEDED`,
`RUNTIME_ERROR`, `COMPILATION_ERROR`, or `OUTPUT_LIMIT_EXCEEDED`). The timeout priority
is subtask, request, then the language-specific worker default described above.

Request payload:

```json
{
  "language": "cpp",
  "fileName": "main.cpp",
  "code": "#include <iostream>\nint main(){long long a,b;std::cin>>a>>b;std::cout<<a+b<<'\\n';}\n",
  "timeoutMs": 2000,
  "memoryMb": 256,
  "subtasks": [
    {
      "timeoutMs": 1000,
      "memoryMb": 256,
      "cases": [
        { "input": "1 2\n", "expectedOutput": "3\n" },
        { "input": "10 20\n", "expectedOutput": "30\n" }
      ]
    },
    {
      "timeoutMs": 2000,
      "memoryMb": 512,
      "cases": [
        { "input": "1000000 2000000\n", "expectedOutput": "3000000\n" }
      ]
    }
  ]
}
```

Response:

```json
{
  "subtasks": [false],
  "passed": false,
  "verdict": "RUNTIME_ERROR",
  "subtaskResults": [
    {
      "passed": false,
      "verdict": "RUNTIME_ERROR",
      "failedCase": 1,
      "message": "Program exited with code 1. ..."
    }
  ]
}
```

An empty `subtasks` list, or a subtask without `cases`, is rejected with an explicit error.

## `/debug`

Starts a Debug Adapter Protocol session. The ack is immediate; events arrive later on
`/debug/event` until one terminal event.

When omitted, `timeoutMs` defaults to 120 seconds for Java and 60 seconds for Go,
JavaScript and Python; `SUBMIT_DEBUG_TIMEOUT_MS` is the maximum.

Request payload:

```json
{
  "requestId": "3f2b6f0e-6b1a-4f0e-9d67-8f3a1c2d4e5f",
  "language": "python3",
  "fileName": "main.py",
  "code": "print(input())\n",
  "input": "hi\n",
  "breakpoints": [2],
  "timeoutMs": 120000
}
```

Ack:

```json
{ "state": "started", "requestId": "3f2b6f0e-6b1a-4f0e-9d67-8f3a1c2d4e5f" }
```

Events on `/debug/event`:

```json
{ "requestId": "uuid", "state": "stopped", "message": "thread 1: breakpoint", "terminal": false }
{ "requestId": "uuid", "state": "output", "output": "hello", "terminal": false }
{ "requestId": "uuid", "state": "continued", "terminal": false }
{ "requestId": "uuid", "state": "terminated", "terminal": true }
```

Timeout without reaching a breakpoint:

```json
{
  "requestId": "uuid",
  "state": "timeout",
  "terminal": true,
  "message": "Execution timed out before reaching a breakpoint"
}
```

The timeout counts only while the program is running; waiting at a breakpoint does not
consume it. The last event always has `terminal: true`, and only one terminal event is
sent.

Control payload on `/debug/control` (`resume`, `pause`, `stepOver`, `stepInto`, `stepOut`,
`stop`, `breakpoints`):

```json
{ "requestId": "uuid", "action": "stepOver" }
```

The desktop editor uses the SIMPLE-IDE I/O panel controls to send these commands and
displays remote events there; it does not start a local debug adapter. See
[the debug client guide](debug.md#desktop-client) for its lifecycle and behavior.

## `/sandbox/status`

```json
{ "connected": true, "waiting": 2, "running": 1, "capacity": 64, "roles": ["all"], "debugEnabled": true }
```

Status is a snapshot of the worker's queue counters, roles and feature state. Reading it
does not occupy or wait behind the execution queue.

## Python client

Install `websockets`, connect to the main server, log in, then send a request and read the
reply on the same route. The self-signed certificate is disabled here for a local example;
verify the fingerprint in a real classroom.

```python
import asyncio
import json
import ssl

import websockets

URL = "wss://192.168.1.42:8443/ws/socket"

context = ssl.create_default_context()
context.check_hostname = False
context.verify_mode = ssl.CERT_NONE  # local example only; verify the pin in class


async def request(ws, route, payload):
    await ws.send(json.dumps({"route": route, "payload": payload}))
    while True:
        message = json.loads(await ws.recv())
        if message.get("route") == route and message.get("response"):
            return message["payload"]
        if message.get("route") == "/debug/event":
            print("debug event:", message["payload"])


async def main():
    async with websockets.connect(URL, ssl=context) as ws:
        login = await request(ws, "/auth/login", {
            "email": "student@example.com",
            "password": "secret",
        })
        assert login["status"] == "sucess", login

        result = await request(ws, "/test", {
            "language": "python3",
            "fileName": "main.py",
            "code": "a, b = map(int, input().split())\nprint(a + b)\n",
            "input": "1 2\n",
            "timeoutMs": 2000,
            "memoryMb": 128,
        })
        print(result)  # {'output': '3\n', 'time': 0.042, 'timeout': False}

        submission = await request(ws, "/submit", {
            "language": "python3",
            "fileName": "main.py",
            "code": "print(sum(map(int, input().split())))\n",
            "timeoutMs": 2000,
            "memoryMb": 128,
            "subtasks": [
                {"cases": [{"input": "1 2\n", "expectedOutput": "3\n"}]},
            ],
        })
        print(submission)  # {'subtasks': [True], 'passed': True}


asyncio.run(main())
```

## Java client

Use the `common` protocol exactly like the rest of the project: build a `SocketMessage`
and encode it with `SocketMessageCodec`. The example is a Tyrus client endpoint; the
request payload is a record so Jackson serializes it in the same shape as the JSON above.

```java
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import jakarta.websocket.ClientEndpoint;
import jakarta.websocket.OnMessage;
import jakarta.websocket.Session;
import org.glassfish.tyrus.client.ClientManager;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;

public final class SubmitClient {

    public record TestRequest(String language, String fileName, String code, String input,
            long timeoutMs, int memoryMb) {
    }

    public record TestResult(String output, Double time, boolean timeout, Boolean compileError) {
    }

    @ClientEndpoint
    public static final class Endpoint {

        private final CompletableFuture<TestResult> result = new CompletableFuture<>();

        @OnMessage
        public void onMessage(String json) throws Exception {
            SocketMessage message = SocketMessageCodec.decode(json);
            if ("/test".equals(message.route()) && message.response()) {
                TestResult value = SocketMessageCodec.fromJsonNode(message.payload(), TestResult.class);
                result.complete(value);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Endpoint endpoint = new Endpoint();
        Session session = ClientManager.createClient()
            .connectToServer(endpoint, URI.create("wss://192.168.1.42:8443/ws/socket"));
        try {
            session.getBasicRemote().sendText(SocketMessageCodec.encode(
                SocketMessage.text("/auth/login",
                    Map.of("email", "student@example.com", "password", "secret"))));

            TestRequest request = new TestRequest("python3", "main.py",
                "a, b = map(int, input().split())\nprint(a + b)\n",
                "1 2\n", 2000, 128);
            session.getBasicRemote().sendText(SocketMessageCodec.encode(
                SocketMessage.text("/test", request)));

            TestResult result = endpoint.result.get();
            System.out.println(result);
        }
        finally {
            session.close();
        }
    }
}
```

`/submit` and `/debug` follow the same pattern: put the JSON fields in a record (or a
`Map`), send `SocketMessage.text(route, payload)`, and decode the response payload back
into `SubmitResult` or the debug event type. For `/debug`, keep the `requestId` and listen
for `/debug/event` frames on the same session.

## Running the worker

```bash
make run-submit                    # combined worker (all roles)
make run-worker WORKER_ROLE=test   # one isolated role: test, debug or submit
make submit-logs                   # follow the combined worker logs
make worker-logs WORKER_ROLE=debug # follow one isolated worker
make submit-status                 # combined worker status + toolchain check
make worker-status WORKER_ROLE=test
make test-submit                   # JUnit tests for every feature present
make verify-worker                 # core login and status checks
make verify-test                   # all languages, errors, timeouts, CPU timing and sandbox checks
make verify-submit                 # all languages, subtask aggregation and O(n)/O(n^2) cases
make verify-debug                  # Java, Go, JavaScript and Python debug sessions
make submit-verify                 # every verification check
```

The verification scripts log in with `tester@xide.local` by default. Override
`SUBMIT_CLIENT_URL`, `SUBMIT_CLIENT_EMAIL` and `SUBMIT_CLIENT_PASSWORD` to point them at
another stack or student. `/test` and `/submit` exercise all ten supported languages;
`/debug` exercises only Java, Go, JavaScript and Python. The test scripts also check
compile errors, timeouts, and O(n)/O(n^2) expected outputs; `/test` confirms that the
reported duration is user CPU time, not wall time. The server accepts one worker connection
at a time, so use the combined worker or one isolated role, not both.

The test targets never call `sudo` and never change the host network. The worker self-test
runs inside the image with `--network none`: its fake server and the worker both use the
container loopback, and the egress firewall is applied only by the image entrypoint, never
by the test harness.

On the host, Docker Compose runs the worker without `sudo`: the compose files grant the
container `NET_ADMIN` (firewall) and `SYS_ADMIN` (namespaces) plus
`seccomp=unconfined`/`apparmor=unconfined`, and the worker joins only the isolated
`submit-network`. Inside the container the worker runs as root only to create namespaces;
every executed program runs as UID/GID 65534 under `nsjail` (both outside and inside the user namespace,
so `RLIMIT_NPROC` is enforced). The execute profile has no external network. The container
firewall additionally allows only `SUBMIT_SERVER_IP:SUBMIT_SERVER_PORT` and Docker DNS.
All SIMPLE-IDE debug adapters and the JDT language server are installed at image build
time by `infra/InstallDebugTools.java`, because the runtime firewall blocks open-vsx.org,
GitHub and the Eclipse download site. Java debugging additionally needs the `java-debug`
OSGi bundle registered in the JDT language server's `osgi.bundles`, and that bundle
requires JavaSE 21, so the worker runs on JDK 21 while compiled code still targets the
JDK 17 toolchain.
