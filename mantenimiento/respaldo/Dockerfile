FROM golang:1.27-bookworm AS cifrado
RUN CGO_ENABLED=0 GOBIN=/opt/age go install filippo.io/age/cmd/age@v1.4.0

FROM ubuntu:26.04

RUN apt-get update \
    && apt-get install -y --no-install-recommends awscli ca-certificates gzip mysql-client \
    && rm -rf /var/lib/apt/lists/*

COPY --from=cifrado /opt/age/age /usr/local/bin/age
WORKDIR /app
COPY backup.sh /app/backup.sh

ENTRYPOINT ["/bin/bash", "/app/backup.sh"]