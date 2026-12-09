# Run simulated client with Ogro exercise

Run the optional Ogro exercise with `make run-ogro-test`. A Python runner starts a
dedicated Docker project containing the generic server, submit worker, and a disposable
database; it does not read `.env`, use the normal server database/network, or add Ogro
behavior to the Java application. The server port is chosen dynamically and bound only
to `127.0.0.1`; project containers, network, volumes, and run-specific images are removed
when the client exits. The test account defaults to `default@xide.local` / `default`,
and the exercise lasts five minutes. The client uses a temporary home for its TOFU
certificate pins, so a pin from a previous run cannot reject the new disposable
certificate when Docker reuses the same localhost port.

## Check the submit AI review manually

`make run-ogro-ai-test` starts the same isolated project with Ollama and seeds a problem
whose only allowed complexity is O(1). It logs in and submits three Python solutions over
the same `/submit` route used when the client clicks **Submit**. The O(1) solution must
pass the AI review; the O(n) and O(n^2) solutions must be rejected. Set `OGRO_AI_MODEL`
to override the default `qwen2.5-coder:3b`.

This target is optional and manual: it downloads and runs a language model, so it is not
part of `make test-all` or CI. Contribute changes to this check only under `infra/ogro`;
none of it is imported by the Java modules.
