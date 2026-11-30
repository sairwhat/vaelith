# Product vision

Vaelith replaces common server-management plugins with one cohesive, configurable ecosystem. It should be usable with only the Minecraft JAR, and optionally connect to a self-hosted dashboard or eventually a managed cloud platform.

## Product surfaces
- Vaelith: modular Paper/Folia plugin (`Vaelith.jar`).
- Vaelith Auth: optional authentication module; official premium identity verification by default and hybrid support as a long-term requirement only where a secure end-to-end flow is proven.
- Vaelith Velocity: companion proxy plugin for identity and network routing.
- Vaelith Connect: authenticated plugin-to-backend communication.
- Vaelith Panel: staff dashboard; Studio is its no-code customization section, not a separate product.
- Vaelith Web: public site, player portal, leaderboards and future storefront.
- Vaelith API: versioned extension interfaces.

White-label server name, colors, logo, language, prefix, messages, public site and visible branding. Internal identity and permission namespace remain stable. Support standalone and networks, with Global, Group and Local data scopes. Independent organizations are isolated tenants.

## Non-goals for first release
Full feature parity with existing plugins, legacy Minecraft versions, arbitrary code execution in Studio, custom plugin loader, full website builder, real-money store, hosted SaaS operations, advanced physics/gameplay plugins. Commercial distribution and monetization require separate review of Minecraft terms, dependency licenses and name/trademark availability.
