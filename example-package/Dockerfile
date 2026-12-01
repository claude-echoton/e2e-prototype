# Template for a project package image: builds on the published Basis image.
# Build and operation: docs/betrieb.md
ARG BASIS_IMAGE
FROM ${BASIS_IMAGE}

USER root
# Replaces the example package of the Basis.
RUN rm -rf /opt/package && mkdir -p /opt/package
COPY . /opt/package
# Additional npm dependencies of a package belong here (build time, never at the customer):
# RUN cd /opt/package && npm ci --omit=dev --ignore-scripts
# The runtime symlink comes last because npm ci replaces node_modules.
RUN mkdir -p /opt/package/node_modules/@basis \
 && ln -s /opt/basis/runtime /opt/package/node_modules/@basis/runtime
USER pwuser
