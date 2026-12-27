# Security

Please don't put security problems into a public issue. Use **Security → Report a vulnerability** on GitHub instead.

Only install APKs from this repository (`apk` folder or Releases), or build the app yourself. Official releases are signed with one key; its certificate has this SHA-256 fingerprint:

    292b03cfe2f45e04bfc162ca3dc561f19d4592a0f6a08034ec9b062b6140ade6

Check it with `apksigner verify --print-certs PhotoCamUltra-….apk`. Android itself refuses updates that are signed with another key.
