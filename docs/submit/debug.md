# Debug execution

`/debug` starts a Debug Adapter Protocol session in the isolated worker. The request is
protected: connect to `/ws/socket`, call `/auth/login`, then start the session on the same
student session. Python, JavaScript, Go and Java are debuggable.

If `timeoutMs` is omitted, the default session budget is 120 seconds for Java and 60
seconds for Go, JavaScript and Python. `SUBMIT_DEBUG_TIMEOUT_MS` caps the language default
and any timeout supplied by the server.

## `/debug` request

```json
{
  "language": "python3",
  "fileName": "main.py",
  "code": "x = 1\nprint(x)\n",
  "input": "",
  "breakpoints": [2],
  "timeoutMs": 120000
}
```

The main server always generates the debug session id, overwrites any `requestId` sent by
the student, and registers the session before forwarding the request to the worker. Only
that student session receives the events and controls the session.

The provided `input` is delivered once at session start and stdin is closed afterward
(EOF). Terminal events contain no cumulative execution-time field.

## Desktop client

The editor tab uses the SIMPLE-IDE editor and its I/O panel. The input area is a free
multiline block: Enter inserts a line break, the client never submits partial input, and
the complete text is sent once when debugging starts. The Debug button sends the current
file contents, that whole input, and one-based breakpoints to `/debug`. The client does
not start a local DAP session: the submit worker launches the SIMPLE-IDE adapter, while
the client reads `/debug/event` and displays output and state changes in the I/O panel.

Continue, Pause, Step Over, Step Into, Step Out, and Stop in that panel send
`/debug/control` requests using the `requestId` returned by `/debug`. The server binds the
session to the authenticated student connection and forwards events only to that
connection. Changing the selected file or closing the editor requests a remote stop.

The desktop request lets the worker infer the language from `fileName`; it does not send
`language` or `timeoutMs`, so the worker applies its configured language default and
maximum. Debug input is sent once at session start and then stdin reaches EOF.

## `/debug` acknowledgement

The worker acknowledges immediately, so the student can keep listening on the same
connection. The debug program runs on the worker's FIFO queue behind any running
submission or test.

```json
{ "state": "started", "requestId": "3f2b6f0e-6b1a-4f0e-9d67-8f3a1c2d4e5f" }
```

## `/debug/event`

State and output events are pushed asynchronously on `/debug/event` until exactly one
terminal event arrives.

```json
{ "requestId": "uuid", "state": "started", "terminal": false }
{ "requestId": "uuid", "state": "stopped", "message": "thread 1: breakpoint", "terminal": false }
{ "requestId": "uuid", "state": "output", "output": "hello", "terminal": false }
{ "requestId": "uuid", "state": "continued", "terminal": false }
{ "requestId": "uuid", "state": "terminated", "terminal": true }
```

States:

- `started`: the adapter accepted the program and the session is running;
- `stopped`: execution reached a breakpoint or finished a step; `message` describes the
  thread and the reason;
- `continued`: execution resumed;
- `output`: one line of program output in `output`;
- `terminated`: the program finished normally (terminal);
- `timeout`: the session budget expired (terminal);
- `error`: the session could not start or failed (terminal).

A timeout without reaching a breakpoint sends:

```json
{
  "requestId": "uuid",
  "state": "timeout",
  "terminal": true,
  "message": "Execution timed out before reaching a breakpoint"
}
```

The timeout counts only while the program is running. Waiting at a breakpoint does not
consume the session budget. The last event always has `terminal: true`, and a session
emits exactly one terminal event.

## `/debug/control`

Control commands are accepted only from the student session that started the debug
session.

```json
{ "requestId": "uuid", "action": "stepOver" }
```

Actions are case-insensitive:

- `resume` (or `continue`) resumes execution;
- `pause` pauses a running program;
- `stepOver` (or `step-over`) executes the current line and stops at the next one;
- `stepInto` (or `step-into`) enters the current call;
- `stepOut` (or `step-out`) finishes the current call;
- `stop` (or `terminate`) closes the session;
- `breakpoints` (or `set-breakpoints`) replaces the breakpoints with the one-based lines
  in the `breakpoints` array.

The reply reports whether the session existed and the action was applied:

```json
{ "ok": true }
```
