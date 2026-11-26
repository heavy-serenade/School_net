# iOS SchoolNet — design

## Intent
Android SchoolNet app routes system DNS to a DoH resolver (AdGuard unfiltered) on Wi-Fi. User wants same on iPhone.

## Goals
- All apps on iPhone use the DoH resolver on Wi-Fi.
- Install with no Mac, no paid Apple Developer account.

## Non-goals / anti-goals
- No connect/disconnect UI. No general VPN. No IP/port/SNI bypass.

## Approaches
- A. DNS settings profile (`.mobileconfig`, `com.apple.dnsSettings.managed`) — free, no app. **Chosen** (user approved).
- B. Swift Network Extension app — needs Mac, Xcode, paid account ($99/yr). Rejected for now.

## Design
- `docs/SchoolNet-DNS.mobileconfig`: DoH `https://unfiltered.adguard-dns.com/dns-query`, bootstrap IPs 94.140.14.140/141. On-demand: Connect on Wi-Fi, Disconnect otherwise (matches Android Wi-Fi-only behavior).
- `docs/index.html`: Korean install page, hosted by GitHub Pages (`/docs` on main).
- Profile is unsigned; iOS shows "not signed" warning.
