#!/bin/bash
# Повторяет настройку nginx после ошибки первой версии скрипта: worker_rlimit_nofile живёт в main-контексте, а не внутри http.
set -e

ssh -o BatchMode=yes root@2.26.10.70 'bash -s' <<'REMOTE'
set -e
VHOST=/etc/nginx/sites-available/offka_models
NGINX_CONF=/etc/nginx/nginx.conf
cp -f "$VHOST" "$VHOST.bak-19dec"
if [ ! -f "$NGINX_CONF.bak-19dec.orig" ]; then cp -f "$NGINX_CONF" "$NGINX_CONF.bak-19dec.orig"; fi

# main context: more open descriptors; http context: bigger sendfile chunks for range reads of huge weights
if ! grep -q 'worker_rlimit_nofile' "$NGINX_CONF"; then
  sed -i '0,/^[[:space:]]*http {/s//worker_rlimit_nofile 65535;\nhttp {\n    sendfile_max_chunk 2m;/' "$NGINX_CONF"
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

        # Model weights are binary and complete: no type sniffing, no compression work.
        default_type application/octet-stream;
        gzip off;

        # Range requests and async file reads keep many parallel downloads cheap for nginx.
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
  cp -f "$NGINX_CONF.bak-19dec.orig" "$NGINX_CONF"
  nginx -t >/dev/null 2>&1 && systemctl reload nginx
  echo "NGINX_ROLLED_BACK_TO_BACKUP"
  exit 1
fi

echo "--- models location after change ---"
sed -n '/location \/models\//,/^    }/p' "$VHOST"
echo "--- main and http level lines ---"
grep -nE 'worker_rlimit_nofile|sendfile_max_chunk' "$NGINX_CONF" || true
REMOTE

echo "--- speed probe from this PC (the VPS uplink is the real limit) ---"
curl -s -o /dev/null -w "single stream: %{speed_download} B/s\n" -r 0-16777215 \
  "https://offagent.online/models/qwen25-coder-15b/llm.mnn.weight"
