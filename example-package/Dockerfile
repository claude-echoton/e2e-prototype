# Vorlage für ein Projektpaket-Image: baut auf dem veröffentlichten Basis-Image auf.
# Build und Betrieb: docs/betrieb.md
ARG BASIS_IMAGE
FROM ${BASIS_IMAGE}

USER root
# Ersetzt das Beispielpaket der Basis.
RUN rm -rf /opt/package && mkdir -p /opt/package
COPY . /opt/package
# Zusätzliche npm-Abhängigkeiten eines Pakets gehören hierher (Build, nie beim Kunden):
# RUN cd /opt/package && npm ci --omit=dev --ignore-scripts
# Der Runtime-Symlink kommt zuletzt, weil npm ci node_modules ersetzt.
RUN mkdir -p /opt/package/node_modules/@basis \
 && ln -s /opt/basis/runtime /opt/package/node_modules/@basis/runtime
USER pwuser
