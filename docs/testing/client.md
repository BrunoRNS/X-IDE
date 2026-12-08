# Run simulated client with Ogro exercise

Run the optional Ogro exercise with `make run-ogro-test`. A Python runner starts a
dedicated Docker project containing the generic server, submit worker, and a disposable
database; it does not read `.env`, use the normal server database/network, or add Ogro
behavior to the Java application. The server port is chosen dynamically and bound only
to `127.0.0.1`; project containers, network, volumes, and run-specific images are removed
when the client exits. The test account defaults to `default@xide.local` / `default`,
and the exercise lasts five minutes.
