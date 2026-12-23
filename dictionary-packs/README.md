# GoreeCloud Dictionary Packs — development editions

Original curated English starter vocabulary, distributed under the repository MIT license (../LICENSE). No third-party corpora, frequency data, user vocabulary or personal information included.

| Edition | Version | Words | SHA-256 |
| --- | --- | ---: | --- |
| networking-1.gcdict | 1 | 38 | a81329ddffebb6db0cd1363892419e5f7a0930506eda016fcb32a19b285fb82e |
| cybersecurity-1.gcdict | 1 | 41 | dd8719f3dac595428d50bcdfd96157b1c9464f0f7cb19f2992503c968ef581bd |

Download the exact raw file from a reviewed commit, retaining the license notice. In a compatible development build, open Dictionary Studio, choose dictionary pack file, select the downloaded file, verify it, then explicitly install. Open installed dictionary packs to include them in Rhythm Lab for that visit; remove individually or close to stop use. No direct network access in the keyboard; the selected document provider may access its own network if a cloud document is chosen. Actual picker/persistence workflow requires device runtime qualification.

Format v1: ASCII LF-delimited, exact magic GC-DICTIONARY-1, catalog ID, version, language en, license MIT, followed by sorted unique lowercase ASCII words of 1–24 letters, final LF. Maximum 64 KiB and 1000 words per pack; only exact catalog SHA-256 bytes are accepted before parsing. No scripts, archives, paths, embedded URLs, model weights or arbitrary provider metadata. The application trust pin is not a portable publisher signature. New editions require source and rights review, explicit catalog changes and tests; arbitrary external files are not accepted. Current files are small starter packs, not comprehensive dictionaries.
