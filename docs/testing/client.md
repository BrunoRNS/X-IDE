# Run simulated client with Ogro exercise

Run the optional Ogro exercise with `make run-ogro-test`. A Python runner starts a
dedicated Docker project containing the generic server, submit worker, an isolated
Ollama service, and a disposable database; it does not read `.env`, use the normal
server database/network, or add Ogro behavior to the Java application. Because the
Ogro test simulates a real exam, a passing **Submit** also runs the AI review like a
real deployment. The server port is chosen dynamically and bound only to
`127.0.0.1`; project containers, network, database/TLS volumes, and run-specific images
are removed when the client exits. The test account defaults to
`default@xide.local` / `default`, and the exercise lasts five minutes. The client uses a
temporary home for its TOFU certificate pins, so a pin from a previous run cannot reject
the new disposable certificate when Docker reuses the same localhost port.

The Ogro Ollama service uses the dedicated `xide-ogro-ai-models` volume (override with
`OGRO_AI_VOLUME`). It is isolated from the default stack's AI service and cache: the
first Ogro run downloads the model into that volume, and later runs reuse it without
touching the system/default Ollama setup. Set `OGRO_AI_MODEL` to override the default
`qwen2.5-coder:3b`.

## Check the submit AI review manually

`make run-ogro-ai-test` starts the same isolated project and shares the dedicated Ogro
model cache. It seeds a problem whose only allowed complexity is O(1), logs in, and
submits three Python solutions over the same `/submit` route used when the client clicks
**Submit**. The O(1) solution must pass the AI review; the O(n) and O(n^2) solutions
must be rejected.

The Ogro targets are optional and manual: they download and run a language model, so
they are not part of `make test-all` or CI. Contribute changes to this check only under
`infra/ogro`; none of it is imported by the Java modules.

## Certificate pin mismatch in normal runs

The Ogro runner isolates its certificate pins, but `make run-server`,
`make run-dev-server`, `make run-client`, and `make run-dev-client` use the persistent
`tls_certs` volume and the regular `~/.xide/trusted-certificates.properties` store. If
the server certificate changes, the client reports
`Could not connect to the server: SSL handshake has failed` and the underlying error is
`The pinned certificate for <host>:<port> changed`. Verify the new fingerprint, remove
only the affected `host:port` entry from the pin file, and reconnect. See
[TLS certificate pin mismatch](../makefile.md#tls-certificate-pin-mismatch) for the
full explanation and recovery steps.
