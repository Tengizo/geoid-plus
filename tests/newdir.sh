#!/bin/bash
# Prints a fresh test folder with a throwaway certificate and a sample PDF.
set -euo pipefail
T=$(mktemp -d "${1:?parent}/t.XXXX"); cd "$T"
openssl req -x509 -newkey rsa:2048 -nodes -keyout ca.key -out ca.crt -days 30 -subj "/CN=GeoID Plus TEST CA" 2>/dev/null
openssl req -newkey rsa:2048 -nodes -keyout leaf.key -out leaf.csr -subj "/CN=TEST USER/serialNumber=00000000000/SN=USER/GN=TEST" 2>/dev/null
printf 'keyUsage=critical,digitalSignature,nonRepudiation\nsubjectAltName=DNS:localhost\n' > ext
openssl x509 -req -in leaf.csr -CA ca.crt -CAkey ca.key -CAcreateserial -days 20 -extfile ext -out leaf.crt 2>/dev/null
openssl pkcs12 -export -inkey leaf.key -in leaf.crt -certfile ca.crt -name 1 -passout pass:test -out leaf.p12
echo "Test document for GeoID Plus" > doc.txt; cupsfilter -m application/pdf doc.txt > "ხელშეკრულება 2026.pdf" 2>/dev/null
echo "$T"
