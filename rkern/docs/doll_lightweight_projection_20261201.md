# Doll world projection — experimental, not production-ready

Base: d048495a44d6aef8a4d1f96eb7fbf3053ee86d29. L1DollInstance directly extends L1Object and uses the existing owner PC controller / wheel. Existing doll-specific spawn packet encoder is unchanged. Normal follow uses the existing two-tile goal selector, shared PathFinder, and world movement packet; cross-map transfer uses the PC's teleport owner. NPC AI, NPC inventory and NPC regeneration are no longer inherited.

Known blockers: external HASTE skill previously targeted the inherited L1Character; the explicit doll skill target/consumption path is not yet implemented. The movement adapter does not preserve every SetMoving collision-response branch; live-client and movement parity checks are needed. Full source type compilation and in-game tests have not been performed. Do not merge into the production branch until these are resolved. Existing material receipt cancellation/refund limitations are unchanged.
