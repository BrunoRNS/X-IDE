# X-IDE database __VERSION__

This bundle runs the MySQL 8.4 database used by the X-IDE site and full servers:

- `mysql`: application database, published on `DB_PORT` (default `3306`)

It is a separate package so the site can be deployed without bundling a database,
or so several site servers can share one database host.

## Requirements

- Docker Engine or Docker Desktop with Compose v2.

## Start

```sh
bash run.sh
```

On Windows, use `run.cmd` or `run.ps1`. The launcher pulls the MySQL image from
the registry, copies `.env.example` to `.env` on first run, and starts the service.

Edit `.env` before the first start: replace `DB_PASSWORD`, `DB_ROOT_PASSWORD`, and
set `DB_NAME`/`DB_USER` to match the values used by the site bundle. Use
`BIND_ADDRESS=0.0.0.0` to let clients on the LAN reach the database.

## Images

The launcher pulls `${XIDE_DB_IMAGE:-mysql:8.4}` from the registry. Override
`XIDE_DB_IMAGE` in `.env` to use your own registry.

If `3306` is already in use on the host, set `DB_PORT=3307` in `.env`; the
container still listens on `3306` and clients use the published port.

## Stop

```sh
docker compose down
```

Add `-v` only when you also want to delete `mysql_data` (all application data).
