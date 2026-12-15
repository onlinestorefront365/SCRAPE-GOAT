FROM node:20-bookworm-slim
RUN apt-get update \
 && apt-get install -y --no-install-recommends python3 python3-pip python3-venv curl ca-certificates git \
 && python3 -m venv /opt/bbot-venv \
 && /opt/bbot-venv/bin/pip install --no-cache-dir --upgrade pip \
 && /opt/bbot-venv/bin/pip install --no-cache-dir bbot \
 && apt-get clean && rm -rf /var/lib/apt/lists/*
ENV PATH="/opt/bbot-venv/bin:${PATH}"
WORKDIR /app
COPY server.js .
EXPOSE 8787
CMD ["node", "server.js"]
