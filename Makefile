.DEFAULT_GOAL := help

MVN_ARGS ?=
COMPOSE_ARGS ?=
COMPOSE := docker compose --env-file .env -f infra/compose.yaml
COMPOSE_DEV := $(COMPOSE) -f infra/compose.dev.yaml

# Docker publishes every classroom port on the host, so a single busy port in
# CLASSROOM_PORT_RANGE (a local service or another stack) aborts `compose up`.
# Pick a free block of the same size and pass it to both Compose and the server,
# so hosted folders stay reachable on the published ports. The server container
# is stopped first: it is recreated anyway and would otherwise keep its own
# ports marked busy, moving the range forward on every restart.
CLASSROOM_PORTS = $(or $(shell python3 scripts/classroom_ports.py),8083-8102)

# Project version comes from VERSION (the single source of truth maintained by
# `make version`). Jar names are version-independent thanks to <finalName> and the
# client shade plugin's outputFile, so a version bump never breaks copy/run scripts.
PROJECT_VERSION := $(strip $(file <VERSION))
ifeq ($(PROJECT_VERSION),)
PROJECT_VERSION := $(strip $(shell python3 scripts/version.py --print))
endif

CLIENT_JAR := client/target/client-all.jar
CLIENT_ENDPOINT ?= wss://localhost:8443/ws/socket
CLIENT_ROUTE ?= /develop/ping
CLIENT_MESSAGE ?= ping
CLIENT_DEV_MODE ?= true
MODEL_NAME ?= qwen2.5-coder:3b
# Isolated worker role used by run-worker, worker-logs and worker-status.
WORKER_ROLE ?= submit
RUN_SERVER_BUILD ?= 1

# Windows support: GNU make on Windows runs recipes with cmd.exe unless SHELL
# points to a POSIX shell (Git Bash/MSYS2). It also defaults SHELL to "sh.exe"
# even when no sh.exe exists, so probe the shell that actually runs: cmd.exe
# does not expand $0 and prints it literally, while a POSIX shell prints its
# own name. Both shells are supported: the recipes use the syntax of the shell
# that actually runs them, and the Maven wrapper is selected accordingly
# (mvnw.cmd for cmd.exe, ./mvnw for POSIX shells).
ifeq ($(OS),Windows_NT)
ifeq ($(basename $(notdir $(SHELL))),cmd)
POSIX_SHELL :=
else
SHELL_PROBE := $(shell echo $$0)
ifneq ($(strip $(SHELL_PROBE)),$$0)
POSIX_SHELL := 1
endif
endif
else
POSIX_SHELL := 1
endif

ifeq ($(POSIX_SHELL),1)
MVNW := ./mvnw
EXIT_FAIL := exit 1
NOOP := :
else
MVNW := mvnw.cmd
EXIT_FAIL := exit /b 1
NOOP := rem
endif

# `make version v1.2.3` passes the version as an extra goal. Give those goals a
# no-op rule so make does not treat them as missing files; the real work is done
# by the `version` target, which reads VERSION_GOALS from MAKECMDGOALS below.
VERSION_GOALS := $(filter-out version version-check,$(filter v%,$(MAKECMDGOALS)))
ifneq ($(strip $(VERSION_GOALS)),)
.PHONY: $(VERSION_GOALS)
$(VERSION_GOALS):
	@python3 scripts/version.py --validate "$@"
endif

ifeq ($(origin V),command line)
VERSION_V := $(V)
endif
ifeq ($(origin VERSION),command line)
VERSION_CLI := $(VERSION)
endif
VERSION_ARG ?= $(strip $(firstword $(VERSION_GOALS)) $(VERSION_V) $(VERSION_CLI))

# Auto-detected LAN IP: source address of the default route, used as TLS_HOST when
# neither the shell environment nor .env defines one. Fallback: hostname -I on
# POSIX shells and Find-NetRoute on Windows cmd.exe.
ifeq ($(POSIX_SHELL),1)
LAN_IP := $(shell ip -4 route get 1.1.1.1 2>/dev/null | sed -n 's/.*src \([0-9.]*\).*/\1/p' | tr -d '\r' | head -n 1)
ifeq ($(LAN_IP),)
LAN_IP := $(shell hostname -I 2>/dev/null | awk '{print $$1}')
endif
ifeq ($(LAN_IP),)
LAN_IP := $(shell powershell -NoProfile -Command "[Console]::Out.Write((Find-NetRoute -RemoteIPAddress 1.1.1.1 | Select-Object -First 1).IPAddress)" 2>/dev/null)
endif
else
LAN_IP := $(shell powershell -NoProfile -Command "[Console]::Out.Write((Find-NetRoute -RemoteIPAddress 1.1.1.1 | Select-Object -First 1).IPAddress)")
endif
LAN_IP := $(strip $(LAN_IP))

# Effective TLS_HOST: shell environment first, then .env, then the auto-detected
# LAN IP. TLS_HOST_AUTO=1 lets the container entrypoint regenerate the self-signed
# certificate when the auto-detected IP is not covered by the persistent one.
ifeq ($(POSIX_SHELL),1)
TLS_HOST_VALUE := $(if $(TLS_HOST),$(TLS_HOST),$(strip $(shell sed -n 's/^TLS_HOST=//p' .env 2>/dev/null | tail -n 1 | tr -d '\r')))
else
TLS_HOST_VALUE := $(if $(TLS_HOST),$(TLS_HOST),$(strip $(shell powershell -NoProfile -Command "if (Test-Path .env) { $$v = Get-Content .env | Where-Object { $$_ -match '^TLS_HOST=' } | Select-Object -Last 1; if ($$v) { [Console]::Out.Write((($$v -replace '^TLS_HOST=','').Trim())) } }")))
endif
ifeq ($(strip $(TLS_HOST_VALUE)),)
TLS_HOST_VALUE := $(LAN_IP)
TLS_HOST_AUTO := 1
endif

.PHONY: all build-client build-server build-server-image build-common build-integration build-all package-all package-server package-client package-server-bundles jpackage
.PHONY: build-submit package-submit test-submit submit-verify run-submit run-worker worker-logs worker-status submit-logs submit-status verify-worker verify-test verify-debug verify-submit
.PHONY: test-client test-server test-common test-integration test-all
.PHONY: run-server run-dev-server run-ogro-test run-ogro-ai-test stop-server server-logs stack-status
.PHONY: run-client run-clients communication-test communication-test-windows remote-test run-dev-client
.PHONY: run-model ensure-network
.PHONY: format lint imports-check imports-apply line-endings-check line-endings-apply
.PHONY: configure version version-check help exit quit

define HELP_TEXT
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
███████████████████████████████▓▓▓▓▓▓▓▓▒▒▓██████████████████████████████████████████████████████████
█████████████████████████████▓▒▒▓▓▓▓▓▓▓▓▒▒▓█████████████████████████████████████████████████████████
████████████████████████████▓▒▒▓▓▓▓▓▓▓▓▓▓▓▓▓████████████████████████████████████████████████████████
████████████████████████████▓▓▓▒░░░▓▓▓▒░░░▓█████████████████████████████████████████████████████████
███████████████████████████▓▓▓▓▓▓▒░░░░░░▓███████▓░░▓█████████░░░████████████████████████████████████
████████████████████████████▓▓▓▓██▓░░░▒▓█████████▒▒▓██▓▒░░░░▓░░░███▒░░░░▒███████████████████████████
████████████████████████████████▓▒░░░░░░▓███████▓░░▓▓░░░▓██▒░░░░█░░░▓██▓░░░█████████████████████████
███████████████████████████████▒░░░▓██▒░░░██████▓░░▒▒░▓██████░░░▒░░░░░░░░░░▓████████████████████████
████████████████████████████████████████████████▓░░▓▒░░██████░░▒▓░░▓████████████████████████████████
████████████████████████████████████████████████▓░░▓█▒░░░░░░░░▓██▓░░░░░░░░▓█████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
████████████████████████████████████████████████████████████████████████████████████████████████████
X-IDE project commands

Build scopes (see each module's src/main/java and src/test/java package-info.java):
  build-common | build-client | build-server | build-integration | build-all
  build-submit | package-submit | test-submit
  package-server | package-all | package-client | package-server-bundles
  jpackage                              Build native client bundle for the host OS/arch (requires JDK 17+ with jpackage)

JUnit scopes:
  test-common | test-client | test-server | test-submit | test-integration | test-all

Code style (LF line endings + Spring Java Format + JavaImportFormatter.java):
  format                              Normalize every text file to LF, rewrite
                                      Java sources and sort imports.
  lint                                Fail on CR line endings, bad formatting
                                      or out-of-order imports.
  line-endings-check | line-endings-apply  Check or normalize LF in all text files.
  imports-check | imports-apply       Check or rewrite import order only.

Runtime:
  build-server-image                  Build the Docker image used by run-server.
  run-server                          Normal run: starts MySQL + Java server +
                                      Nginx with the resources baked into the
                                      image. Rebuilds the image without cache
                                      after package-server (RUN_SERVER_BUILD=0
                                      skips the rebuild and uses a preloaded
                                      image). Template/static edits need a
                                      rebuild; use run-dev-server instead.
                                      Generates a persistent self-signed TLS
                                      certificate. TLS_HOST is auto-detected
                                      from the LAN IP when unset; keep
                                      BIND_ADDRESS=0.0.0.0 so student clients
                                      on the LAN can connect. The server prints
                                      the student WSS URL and fingerprint.
                                      --user/--password: not yet implemented.
  stop-server | server-logs | stack-status
  run-submit | submit-logs | submit-status
                                      Start the combined worker (all roles), follow
                                      its logs, or show its container and toolchain
                                      check. The worker connects outbound only and
                                      accepts a single pinned main-server IP.
  run-worker WORKER_ROLE=test|debug|submit
                                      Start one isolated worker role instead of the
                                      combined worker. The server accepts one worker
                                      connection at a time, so use either the combined
                                      worker or one isolated role, not both.
  worker-logs | worker-status         Follow or inspect the isolated worker selected
                                      by WORKER_ROLE (default: submit).
  verify-worker                       Check login and the core worker status.
  verify-test | verify-debug | verify-submit
                                      Run the end-to-end checks of one feature.
  submit-verify                       Run every worker verification check:
                                      /test, /submit, /debug, valid and invalid
                                      debug code. Configurable with
                                      SUBMIT_CLIENT_URL/EMAIL/PASSWORD.
  run-dev-server                      Dev run: same MySQL/nginx/ports as
                                      run-server plus the submit worker, and
                                      adds infra/compose.dev.yaml. It builds the
                                      image with cache and bind-mounts
                                      server/src/main/resources into the
                                      full-server container with XIDE_DEV_RESOURCES
                                      and the Thymeleaf cache off. It also sets
                                      XIDE_SEED_DEMO_DATA=true and generates
                                      SUBMIT_WORKER_TOKEN in .env when it is
                                      missing (server and worker share it). Edit
                                      templates/*.html or public/* and just
                                      refresh the browser (no rebuild). Java
                                      changes still require package-server and
                                      an image rebuild/restart.
  run-ogro-test                       Run Ogro in a dedicated Docker project
                                      with a private database, submit worker and
                                      isolated Ollama AI review. Reuses a dedicated
                                      Ogro-only model cache after the first run.
  run-ogro-ai-test                    Manual AI review check of the real /submit
                                      stage in a disposable project. Shares the
                                      isolated Ogro model cache and verifies O(1)
                                      is accepted while O(n) and O(n^2) are
                                      rejected. Not part of CI/test-all.
  run-model                           Start Ollama and download MODEL_NAME.
                                      Default: qwen2.5-coder:3b (CPU).
                                      Use MODEL_NAME=qwen2.5-coder:1.5b for faster inference.
  run-client                          Normal client: packages the client (tests
                                      run) and opens the window to enter the
                                      server IP, then sends CLIENT_MESSAGE to
                                      CLIENT_ROUTE. The packaged JAR runs with
                                      kiosk rules, so the single-monitor
                                      requirement is enforced. First WSS
                                      connection verifies a server fingerprint.
                                      XIDE_TLS_FINGERPRINT supports automation.
                                      --user/--password: not yet implemented.
  run-dev-client                      Dev client: same window/route/message as
                                      run-client, but packages with
                                      -DskipTests and enables development mode
                                      (CLIENT_DEV_MODE=true), relaxing kiosk
                                      restrictions such as the single-monitor
                                      requirement. Set CLIENT_DEV_MODE=false to
                                      test kiosk behavior. Use run-client for
                                      the normal classroom run.
  communication-test                  Verify ping/pong in both directions through
                                      the running stack (bash script).
  communication-test-windows          Same check via Windows PowerShell.
  run-clients --count N               not yet implemented
  remote-test                         Send a ping to URL=wss://host:8443/ws/socket.
                                      Verify the server fingerprint on first contact;
                                      XIDE_TLS_FINGERPRINT supports automation.
                                      --user/--password: not yet implemented.

Project:
  configure | help | exit | quit
  version [V=v1.2.3]            Set the release version in VERSION, all pom.xml
                                files and the client's --version output.
                                Also accepts: make version v1.2.3 or
                                make version VERSION=1.2.3. With no argument,
                                the highest local vX.Y.Z tag is used.
                                Javadoc @since tags are never changed.
  version-check                 Fail if VERSION, the POMs and the client disagree.

Example local workflow:
  run-server                          # starts the stack
  communication-test                  # ping/pong both ways through the stack
  run-client                          # normal client (kiosk rules)
  run-client CLIENT_ROUTE=/develop/ping
  run-dev-client                      # client with kiosk restrictions relaxed
  stop-server

Optional Maven options: MVN_ARGS='-DskipTests'
Optional Compose options: COMPOSE_ARGS='--remove-orphans'
Optional client dev mode: CLIENT_DEV_MODE=false (run-dev-client only)
endef

help:
	$(info $(HELP_TEXT))
	@$(NOOP)

all: build-all

build-common:
	$(MVNW) $(MVN_ARGS) -pl common compile

build-client:
	$(MVNW) $(MVN_ARGS) -pl client -am compile

build-server:
	$(MVNW) $(MVN_ARGS) -pl server -am compile

build-submit:
	$(MVNW) $(MVN_ARGS) -pl submit -am compile

build-integration:
	$(MVNW) $(MVN_ARGS) -pl client -am test-compile

build-all:
	$(MVNW) $(MVN_ARGS) compile

package-all:
	$(MVNW) $(MVN_ARGS) package

package-server:
	$(MVNW) $(MVN_ARGS) -B -ntp -pl server -am -DskipTests package

package-submit:
	$(MVNW) $(MVN_ARGS) -B -ntp -pl submit -am -DskipTests package

# The Docker image copies server/target/server.jar, so package the server first.
package-server-bundles: package-server
	python3 scripts/package-server.py --variant all --version $(PROJECT_VERSION) --platforms linux/amd64,linux/arm64 --output-dir dist

package-client:
	$(MVNW) $(MVN_ARGS) -B -ntp -pl client -am -DskipTests package
	python3 scripts/package-client.py --target auto --version $(PROJECT_VERSION) --output-dir dist

jpackage: package-client
	@echo "Client bundle created in dist/"

test-client:
	$(MVNW) $(MVN_ARGS) -pl client -am test

test-server:
	$(MVNW) $(MVN_ARGS) -pl server -am test

test-submit:
	$(MVNW) $(MVN_ARGS) -pl submit -am test

# Requires the full-server, mysql and worker services to be running. Each role
# also has its own script, so `submit-verify` is the combined check.
verify-worker:
	python3 scripts/verify-worker.py

verify-test:
	python3 scripts/verify-test.py

verify-debug:
	python3 scripts/verify-debug.py

verify-submit:
	python3 scripts/verify-submit.py

submit-verify: verify-worker verify-test verify-debug verify-submit

test-common:
	$(MVNW) $(MVN_ARGS) -pl common test

test-integration:
	$(MVNW) $(MVN_ARGS) -pl client -am test -Dsocket.it=true

test-all:
	$(MVNW) $(MVN_ARGS) test

line-endings-check:
	python3 scripts/line_endings.py --check

line-endings-apply:
	python3 scripts/line_endings.py --apply

format: line-endings-apply imports-apply
	$(MVNW) $(MVN_ARGS) spring-javaformat:apply

lint: line-endings-check imports-check
	$(MVNW) $(MVN_ARGS) spring-javaformat:validate

imports-check:
	java scripts/JavaImportFormatter.java --check

imports-apply:
	java scripts/JavaImportFormatter.java --apply

version:
	@python3 scripts/version.py $(if $(VERSION_ARG),"$(VERSION_ARG)")

version-check:
	@python3 scripts/version.py --check

ifeq ($(POSIX_SHELL),1)
configure:
	@if [ -e .env ]; then \
		echo ".env already exists; leaving it unchanged."; \
	else \
		cp .env.example .env && \
		echo "Created .env from .env.example; replace the example database passwords before starting."; \
	fi
else
configure:
	@if exist .env (echo .env already exists; leaving it unchanged.) else (copy /Y .env.example .env >NUL && echo Created .env from .env.example; replace the example database passwords before starting.)
endif


build-server-image: configure package-server
	$(COMPOSE) build --no-cache full-server

run-server: configure ensure-network

ifeq ($(RUN_SERVER_BUILD),1)
run-server: package-server
endif
	$(if $(TLS_HOST_AUTO),$(info TLS_HOST not set; auto-detected LAN IP: $(LAN_IP)),$(if $(TLS_HOST_VALUE),,$(info No LAN IP detected and no TLS_HOST set; the stack will fall back to localhost.)))
ifeq ($(RUN_SERVER_BUILD),1)
	$(COMPOSE) build --no-cache full-server
endif
	-$(COMPOSE) stop full-server
ifeq ($(POSIX_SHELL),1)
	CLASSROOM_PORT_RANGE='$(CLASSROOM_PORTS)' TLS_HOST='$(TLS_HOST_VALUE)' TLS_HOST_AUTO='$(TLS_HOST_AUTO)' $(COMPOSE) up --force-recreate $(if $(filter 0,$(RUN_SERVER_BUILD)),--no-build,) $(COMPOSE_ARGS) full-server
else
	set "CLASSROOM_PORT_RANGE=$(CLASSROOM_PORTS)" && set "TLS_HOST=$(TLS_HOST_VALUE)" && set "TLS_HOST_AUTO=$(TLS_HOST_AUTO)" && $(COMPOSE) up --force-recreate $(if $(filter 0,$(RUN_SERVER_BUILD)),--no-build,) $(COMPOSE_ARGS) full-server
endif

# Dev loop: same stack as run-server, but the image is built with cache and the
# server resources directory is bind-mounted (infra/compose.dev.yaml). HTML and
# static asset edits are picked up on browser refresh; restart is only needed
# for Java source changes (rebuild with: make package-server && docker compose
# --env-file .env -f infra/compose.yaml -f infra/compose.dev.yaml build full-server).
run-dev-server: configure package-server package-submit ensure-network 
	$(if $(TLS_HOST_AUTO),$(info TLS_HOST not set; auto-detected LAN IP: $(LAN_IP)),$(if $(TLS_HOST_VALUE),,$(info No LAN IP detected and no TLS_HOST set; the stack will fall back to localhost.)))
	$(COMPOSE) build full-server
	$(info Dev mode: server/src/main/resources is bind-mounted; edit templates/*.html or public/* and refresh the browser.)
	@python3 scripts/dev_worker_token.py
	-$(COMPOSE) stop full-server
ifeq ($(POSIX_SHELL),1)
	CLASSROOM_PORT_RANGE='$(CLASSROOM_PORTS)' TLS_HOST='$(TLS_HOST_VALUE)' TLS_HOST_AUTO='$(TLS_HOST_AUTO)' $(COMPOSE_DEV) up --force-recreate $(COMPOSE_ARGS) full-server submit
else
	set "CLASSROOM_PORT_RANGE=$(CLASSROOM_PORTS)" && set "TLS_HOST=$(TLS_HOST_VALUE)" && set "TLS_HOST_AUTO=$(TLS_HOST_AUTO)" && $(COMPOSE_DEV) up --force-recreate $(COMPOSE_ARGS) full-server submit
endif

run-ogro-test: package-server package-submit
	$(MVNW) $(MVN_ARGS) -B -ntp -pl client -am -DskipTests package
	python3 infra/ogro/run.py

# Manual, isolated check of the real /submit AI stage. It starts Ollama in a disposable
# project and verifies that an O(1) solution is accepted while O(n) and O(n^2) are not.
# It is intentionally not part of test-all or CI because it downloads and runs a model.
run-ogro-ai-test: package-server package-submit
	python3 infra/ogro/run.py --ai-review

run-submit: configure package-submit ensure-network
	$(COMPOSE) up -d --build $(COMPOSE_ARGS) submit

run-worker: configure package-submit ensure-network
	$(COMPOSE) --profile $(WORKER_ROLE) up -d --build $(COMPOSE_ARGS) worker-$(WORKER_ROLE)

submit-logs:
	$(COMPOSE) logs --follow $(COMPOSE_ARGS) submit

submit-status:
	$(COMPOSE) ps submit $(COMPOSE_ARGS)
	$(COMPOSE) exec -T submit java -jar /opt/xide/submit-all.jar --check-toolchains

worker-logs:
	$(COMPOSE) --profile $(WORKER_ROLE) logs --follow $(COMPOSE_ARGS) worker-$(WORKER_ROLE)

worker-status:
	$(COMPOSE) --profile $(WORKER_ROLE) ps $(COMPOSE_ARGS) worker-$(WORKER_ROLE)
	$(COMPOSE) --profile $(WORKER_ROLE) exec -T worker-$(WORKER_ROLE) java -jar /opt/xide/submit-all.jar --check-toolchains

run-model: configure ensure-network
	$(COMPOSE) up -d --wait $(COMPOSE_ARGS) ollama
	$(COMPOSE) exec -T ollama ollama pull "$(MODEL_NAME)"

stop-server:
	$(COMPOSE) down $(COMPOSE_ARGS)

server-logs:
	$(COMPOSE) logs --follow $(COMPOSE_ARGS)

stack-status:
	$(COMPOSE) ps

run-client:
	$(MVNW) $(MVN_ARGS) -pl client -am package
	java -jar $(CLIENT_JAR) "$(CLIENT_ROUTE)" --message "$(CLIENT_MESSAGE)"

run-dev-client:
	$(MVNW) $(MVN_ARGS) -DskipTests -pl client -am package
	java -Dxide.dev.mode=$(CLIENT_DEV_MODE) -jar $(CLIENT_JAR) "$(CLIENT_ROUTE)" --message "$(CLIENT_MESSAGE)"
communication-test:
	$(MVNW) $(MVN_ARGS) -pl client -am package
ifeq ($(POSIX_SHELL),1)
	CLIENT_ENDPOINT="$(CLIENT_ENDPOINT)" bash infra/communication-test.sh
else
	set "CLIENT_ENDPOINT=$(CLIENT_ENDPOINT)" && bash infra/communication-test.sh
endif

communication-test-windows:
	$(MVNW) $(MVN_ARGS) -pl client -am package
ifeq ($(POSIX_SHELL),1)
	CLIENT_ENDPOINT="$(CLIENT_ENDPOINT)" powershell -NoProfile -ExecutionPolicy Bypass -File infra/communication-test.ps1
else
	set "CLIENT_ENDPOINT=$(CLIENT_ENDPOINT)" && powershell -NoProfile -ExecutionPolicy Bypass -File infra/communication-test.ps1
endif

run-clients:
	@echo run-clients: not yet implemented
	@$(EXIT_FAIL)

remote-test:
ifeq ($(strip $(URL)),)
	@echo remote-test: URL is required, e.g. make remote-test URL=wss://host:8443/ws/socket
	@$(EXIT_FAIL)
else
	$(MVNW) $(MVN_ARGS) -pl client -am package
	java -jar $(CLIENT_JAR) --endpoint "$(URL)" "$(CLIENT_ROUTE)" --message "$(CLIENT_MESSAGE)"
endif
ensure-network:
	docker network inspect xide-network >/dev/null 2>&1 || docker network create xide-network

exit quit:
	@echo bye
