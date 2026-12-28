
docker-rm:
	docker compose rm --force

docker-down:
	docker compose down --remove-orphans

docker-up: docker-down docker-rm
	docker compose up

repl:
	lein with-profile +test repl

.PHONY: test
test:
	lein test
