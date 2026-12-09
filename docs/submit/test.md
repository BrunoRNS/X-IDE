# `/test` Route

The `/test` route compiles a program once (when the language needs it), runs it once with
the complete standard input, and returns the merged stdout/stderr. It is a protected
student route: connect to `/ws/socket`, send `/auth/login`, then send `/test` on the same
session. The main server forwards the request to the isolated worker and relays the
correlated response.

## Request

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

| Field | Required | Meaning |
| --- | --- | --- |
| `language` | no | Language id such as `python3` or `cpp`; inferred from `fileName` when absent. |
| `fileName` | no | Source file name; defaults to the language's standard name. |
| `code` | yes | Source code written into the private workspace. |
| `input` | no | Standard input delivered all at once and closed with EOF. |
| `timeoutMs` | no | Execution timeout; defaults to the language-specific worker timeout. |
| `memoryMb` | no | Memory limit override; defaults to the worker configuration. |

When `timeoutMs` is omitted, the worker scales its `SUBMIT_DEFAULT_TIMEOUT_MS` base
(5000 ms by default): C/C++/Go/Rust use 1×, Java/C#/JavaScript/Python 2×, Groovy 3× and
Kotlin 4×. An explicit timeout from the server takes precedence, subject to the configured
maximum.

## Response

Success:

```json
{ "output": "...", "time": 0.042, "timeout": false }
```

`time` is the program's user CPU time in seconds in the Docker worker; compilation,
waiting and system CPU time are excluded. The timeout remains a wall-clock limit.
`output` contains stdout and stderr merged in the order the process wrote them.

Timeout (`time` is `null`; the partial output is returned):

```json
{ "output": "parcial...", "time": null, "timeout": true }
```

Compilation error (`compileError` appears only in this case, with `time` `null`):

```json
{ "output": "main.cpp:3: error: ...", "time": null, "timeout": false, "compileError": true }
```

The response always has `output`, `time` and `timeout`. `compileError` is omitted unless
compilation failed, so a missing `compileError` means the program compiled and ran.

## Example

```python
import json

result = await request(ws, "/test", {
    "language": "python3",
    "fileName": "main.py",
    "code": "a, b = map(int, input().split())\nprint(a + b)\n",
    "input": "1 2\n",
    "timeoutMs": 2000,
    "memoryMb": 128,
})
assert result["output"] == "3\n"
assert result["timeout"] is False
```

## Desktop client

The Test button sends the current file and the complete console input. The input area is a
free multiline block: Enter inserts a line break, and the client never submits partial
input while the program runs.
