# `/submit` contract

`/submit` compiles a submission once and runs every case of every subtask. The request
and the response are JSON payloads carried by the usual `SocketMessage` frame. The route
is protected: log in through `/ws/socket`, then send `/submit` on the same session.

## Request

```json
{
  "problemId": 1,
  "language": "python3",
  "fileName": "main.py",
  "code": "print(sum(map(int, input().split())))\n",
  "timeoutMs": 2000,
  "memoryMb": 128,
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

- `problemId` is the database id of the problem being submitted.
- `language` is the language id; when absent, it is inferred from `fileName`.
- `timeoutMs` and `memoryMb` are the request-wide defaults. A subtask timeout overrides
  the request timeout; when both are absent, the language-specific worker default applies.
  The configured maximum caps every timeout.
- A timeout is a separate execution-time budget for each subtask. The worker starts that
  budget after compilation and consumes it across that subtask's cases; other subtasks,
  network transit, queueing, and the server's wait for the worker do not consume it.
- Each subtask carries one or more `cases`, each with `input` and `expectedOutput`.
- The source is compiled once and reused by every case. Each case runs in a new process.
- A case passes when the program exits successfully within the subtask's remaining
  execution budget and the normalized output equals `expectedOutput`.
- A subtask passes only when **all** of its cases pass (the AND of the cases).
- `passed` is the AND of every subtask.
- An empty `subtasks` list, or a subtask without `cases`, is rejected with an error.

When no timeout is supplied, the worker scales its `SUBMIT_DEFAULT_TIMEOUT_MS` base
(5000 ms by default): C/C++/Go/Rust use 1×, Java/C#/JavaScript/Python 2×, Groovy 3× and
Kotlin 4×.

## Response

```json
{
  "subtasks": [true, false],
  "passed": false,
  "verdict": "TIME_LIMIT_EXCEEDED",
  "subtaskResults": [
    { "passed": true, "verdict": "ACCEPTED", "failedCase": null, "message": "" },
    {
      "passed": false,
      "verdict": "TIME_LIMIT_EXCEEDED",
      "failedCase": 2,
      "message": "Subtask exceeded its 10000 ms execution-time limit."
    }
  ],
  "submissionId": 42,
  "codeReviewPassed": null,
  "codeReviewError": null
}
```

`subtasks` and `subtaskResults` have one entry per requested subtask, in request order.
`verdict` reports the overall result; a failed subtask identifies its first failing case
and reason. Verdicts include `WRONG_ANSWER`, `TIME_LIMIT_EXCEEDED`, `RUNTIME_ERROR`,
`COMPILATION_ERROR`, and `OUTPUT_LIMIT_EXCEEDED`. `submissionId` is the persisted database
id. When all tests pass, `codeReviewPassed` reports the optional AI review; the review does
not change the judge result. It is `null` when the tests fail or the review is unavailable,
in which case `codeReviewError` explains the temporary failure.

## Example

```json
{
  "problemId": 1,
  "language": "python3",
  "fileName": "main.py",
  "code": "print(sum(map(int, input().split())))\n",
  "timeoutMs": 2000,
  "memoryMb": 128,
  "subtasks": [
    { "cases": [{ "input": "1 2\n", "expectedOutput": "3\n" }] },
    { "cases": [{ "input": "1 2\n", "expectedOutput": "4\n" }] }
  ]
}
```

The first subtask passes and the second fails, so the response is:

```json
{
  "subtasks": [true, false],
  "passed": false,
  "verdict": "WRONG_ANSWER",
  "subtaskResults": [
    { "passed": true, "verdict": "ACCEPTED", "failedCase": null, "message": "" },
    {
      "passed": false,
      "verdict": "WRONG_ANSWER",
      "failedCase": 1,
      "message": "Output did not match the expected result."
    }
  ],
  "submissionId": 42,
  "codeReviewPassed": null,
  "codeReviewError": null
}
```

`python3 scripts/verify-submit.py` runs exactly this check against a running stack.

## Desktop client

The Submit button sends the current file and the selected problem's id; the server builds
the subtasks from the problem's stored solutions. The console input is used by Test and
Debug, not by `/submit`. The AI review is printed after the subtask results as the final
judged stage.
