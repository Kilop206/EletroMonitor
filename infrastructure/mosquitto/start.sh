#!/bin/sh
set -eu

umask 077
runtime=/mosquitto/runtime
mkdir -p "$runtime" /mosquitto/data
for file in server.crt server.key admin-password; do
    test -s "/run/mqtt/$file"
    cp "/run/mqtt/$file" "$runtime/$file"
    chown mosquitto:mosquitto "$runtime/$file"
    chmod 400 "$runtime/$file"
done
chown mosquitto:mosquitto "$runtime" /mosquitto/data
chmod 700 /mosquitto/data

exec /usr/sbin/mosquitto -c /etc/eletromonitor/mosquitto.conf
