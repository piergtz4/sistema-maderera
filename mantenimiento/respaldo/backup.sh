#!/usr/bin/env bash
set -euo pipefail
umask 077

: "${DB_HOST:?Falta DB_HOST}" "${DB_PORT:?Falta DB_PORT}" "${DB_NAME:?Falta DB_NAME}"
: "${DB_USER:?Falta DB_USER}" "${DB_PASSWORD:?Falta DB_PASSWORD}"
: "${BACKUP_RECIPIENT:?Falta BACKUP_RECIPIENT}"
: "${BUCKET_NAME:?Falta BUCKET_NAME}" "${BUCKET_ENDPOINT:?Falta BUCKET_ENDPOINT}"
: "${AWS_ACCESS_KEY_ID:?Falta AWS_ACCESS_KEY_ID}"
: "${AWS_SECRET_ACCESS_KEY:?Falta AWS_SECRET_ACCESS_KEY}"

archivo="maderpro-$(date -u +%Y%m%dT%H%M%SZ).sql.gz.age"
temporal=$(mktemp -d)

limpiar() {
    rm -f -- "$temporal/mysql.cnf" "$temporal/aws.conf" "$temporal/$archivo"
    rmdir -- "$temporal"
}
trap limpiar EXIT

clave=${DB_PASSWORD//\\/\\\\}
clave=${clave//\"/\\\"}
clave=${clave//$'\n'/\\n}
clave=${clave//$'\r'/\\r}
printf '[client]\npassword="%s"\n' "$clave" > "$temporal/mysql.cnf"

mysqldump --defaults-file="$temporal/mysql.cnf" --host="$DB_HOST" \
    --port="$DB_PORT" --user="$DB_USER" --single-transaction --quick \
    --no-tablespaces --set-gtid-purged=OFF -- "$DB_NAME" \
    | gzip -c | age -r "$BACKUP_RECIPIENT" -o "$temporal/$archivo"

export AWS_CONFIG_FILE="$temporal/aws.conf"
export AWS_DEFAULT_REGION="${AWS_DEFAULT_REGION:-auto}"
export AWS_REQUEST_CHECKSUM_CALCULATION=WHEN_REQUIRED

aws configure set s3.addressing_style virtual
aws --endpoint-url "$BUCKET_ENDPOINT" s3 cp "$temporal/$archivo" \
    "s3://$BUCKET_NAME/mysql/$archivo" --only-show-errors

printf 'Respaldo guardado: mysql/%s\n' "$archivo"

mysql --defaults-file="$temporal/mysql.cnf" \
    --host="$DB_HOST" --port="$DB_PORT" --user="$DB_USER" --database="$DB_NAME" \
    --execute="
        INSERT INTO respaldos_mysql (archivo, creado_en_utc)
        VALUES ('$archivo', UTC_TIMESTAMP())
        ON DUPLICATE KEY UPDATE creado_en_utc = UTC_TIMESTAMP();
    "

printf 'Respaldo registrado en MySQL: %s\n' "$archivo"
