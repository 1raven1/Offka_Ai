#!/bin/bash
# Tune nginx on the VPS so model files leave the server as fast as the uplink allows (measured ~25 Mbit/s).
# Runs from WSL: wsl -d Ubuntu-24.04 -- bash /mnt/f/Dewiar/Projects/AI/Offka_Ai/ml_tools/_vps_tune.sh
set -e

ssh -o BatchMode=yes root@2.26.10.70 'bash -s' <<'REMOTE'
set -e
VHOST=/etc/nginx/sites-available/offka_models
NGINX_CONF=/etc/nginx/nginx.conf
cp -f "$VHOST" "$VHOST.bak-19dec"
cp -f "$NGINX_CONF" "$NGINX_CONF.bak-19dec"

# http level: more open descriptors and bigger sendfile chunks (range reads of multi-gigabyte weights)
if ! grep -q 'sendfile_max_chunk' "$NGINX_CONF"; then
  sed -i '0,/^[[:space:]]*http {/s//http {\n    worker_rlimit_nofile 65535;\n    sendfile_max_chunk 2m;/' "$NGINX_CONF"
fi

cat > "$VHOST" <<'VHOST_EOF'
server {

    root /var/www/offka_models;
    index index.html;
    server_name offagent.ru www.offagent.ru offagent.online www.offagent.online _;

    sendfile on;
    tcp_nopush on;
    tcp_nodelay on;

    location / {
        try_files $uri $uri/ =404;
    }

    location /models/ {
        autoindex on;
        autoindex_exact_size off;

        # Model weights are already binary and complete: no content-type sniffing, no compression work.
        default_type application/octet-stream;
        gzip off;

        # Range requests + async file reads keep many parallel downloads cheap for nginx.
        aio threads;
        output_buffers 8 512k;
        send_lowat 65536;
        add_header Accept-Ranges bytes always;
        add_header Cache-Control "public, immutable";

        try_files $uri $uri/ =404;
    }

    listen [::]:443 ssl ipv6only=on; # managed by Certbot
    listen 443 ssl; # managed by Certbot
    ssl_certificate /etc/letsencrypt/live/offagent.online/fullchain.pem; # managed by Certbot
    ssl_certificate_key /etc/letsencrypt/live/offagent.online/privkey.pem; # managed by Certbot
    include /etc/letsencrypt/options-ssl-nginx.conf; # managed by Certbot
    ssl_dhparam /etc/letsencrypt/ssl-dhparams.pem; # managed by Certbot

}
server {
    if ($host = www.offagent.ru) {
        return 301 https://$host$request_uri;
    } # managed by Certbot


    if ($host = offagent.ru) {
        return 301 https://$host$request_uri;
    } # managed by Certbot


    if ($host = www.offagent.online) {
        return 301 https://$host$request_uri;
    } # managed by Certbot


    if ($host = offagent.online) {
        return 301 https://$host$request_uri;
    } # managed by Certbot


    listen 80 default_server;
    listen [::]:80 default_server;
    server_name offagent.ru www.offagent.ru offagent.online www.offagent.online _;
    return 404; # managed by Certbot

}
VHOST_EOF

if nginx -t; then
  systemctl reload nginx
  echo "NGINX_RELOADED_OK"
else
  cp -f "$VHOST.bak-19dec" "$VHOST"
  cp -f "$NGINX_CONF.bak-19dec" "$NGINX_CONF"
  nginx -t >/dev/null 2>&1 && systemctl reload nginx
  echo "NGINX_ROLLED_BACK_TO_BACKUP"
  exit 1
fi

echo "--- models vhost after change ---"
sed -n '/location \/models\//,/}/p' "$VHOST"
echo "--- http level ---"
grep -nE 'worker_rlimit_nofile|sendfile_max_chunk' "$NGINX_CONF" || true
echo "--- range probe (15B weight, 4 MiB slice) ---"
curl -s -o /dev/null -D - -r 0-4194303 "http://127.0.0.1/models/qwen25-coder-15b/llm.mnn.weight" -H 'Host: offagent.online' | head -n 8
REMOTE

echo "--- download speed from this PC (VPS uplink is the limit, not nginx) ---"
curl -s -o /dev/null -w "single stream: %{speed_download} B/s\n" -r 0-16777215 \
  "https://offagent.online/models/qwen25-coder-15b/llm.mnn.weight"
