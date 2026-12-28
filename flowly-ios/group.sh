#!/bin/bash
set -eu
mkdir -p build
curl -fsSL https://raw.githubusercontent.com/bcgit/bc-java/r1rv84/core/src/main/java/org/bouncycastle/crypto/agreement/jpake/JPAKEPrimeOrderGroups.java -o build/groups
echo '3f87219963705d48a2a518703c6acd74dc210068e2c664888e19210e85dded76  build/groups' | sha256sum -c -
python3 - <<'PY'
import re
text=open('build/groups').read().split('NIST_3072 =')[-1]
nums=[''.join(re.findall('"([A-F0-9]+)"',v)) for v in text.split('new BigInteger(')[1:]]
assert list(map(len,nums))==[768,64,768]
open('build/group.h','w').writelines('#define GROUP_%s "%s"\n'%v for v in zip('PQG',nums))
PY
