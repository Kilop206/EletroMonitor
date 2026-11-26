FROM eclipse-mosquitto:2.1.4-alpine
USER root
COPY mosquitto.conf /etc/eletromonitor/mosquitto.conf
COPY start.sh /usr/local/bin/eletromonitor-broker
ENTRYPOINT ["/bin/sh", "/usr/local/bin/eletromonitor-broker"]
