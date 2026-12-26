# Running ReChord's party server

Do not use `deploy/setup.sh` on a shared server. It is BitChord's own installer: it
replaces the web server, firewall, swap and network settings of the whole machine.

This folder runs the party server and a Cloudflare tunnel in two small containers.
Nothing else on the machine changes and no port is opened.

1. In the Cloudflare dashboard, create a tunnel named `rechord-party`, with the public
   hostname `party.sankethsh.dev` pointing to `http://party:8000`.
2. Copy `compose.yaml` to a folder on the server, for example `/opt/rechord-party`.
3. Put the tunnel token in a file named `tunnel_token` next to it, then:
   `sudo chown 65532 tunnel_token && sudo chmod 400 tunnel_token`
4. `sudo docker compose up -d`
5. Check: `https://party.sankethsh.dev/healthz` answers `"ok":true`.

Update: `sudo docker compose pull && sudo docker compose up -d`. This ends running parties.
Remove: `sudo docker compose down`, then delete the folder and the tunnel.
