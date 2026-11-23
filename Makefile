SHELL := bash
.SHELLFLAGS := -eu -o pipefail -c

TOKEN_URL := http://localhost:8080/realms/mako/protocol/openid-connect/token

.PHONY: build test it fmt up down token token-vertrieb

build:
	./mvnw -B -DskipTests package

test:
	./mvnw -B test

it:
	./mvnw -B verify

fmt:
	./mvnw -B spotless:apply

.env:
	cp .env.example .env

up: .env
	docker compose up -d --build --wait

down:
	docker compose down

token:
ifneq ($(origin USER),command line)
	$(error Benutzer fehlt: make token USER=sachbearbeitung)
endif
	@curl -fsS $(TOKEN_URL) \
		-d grant_type=password \
		-d client_id=mako-lokal-test \
		-d username=$(USER) \
		--data-urlencode password=nur-lokal-$(USER) \
		| sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p'

token-vertrieb:
	@curl -fsS $(TOKEN_URL) \
		-d grant_type=client_credentials \
		-d client_id=mako-vertrieb \
		-d client_secret=nur-lokal-mako-vertrieb \
		| sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p'
