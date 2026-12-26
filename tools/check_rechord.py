from pathlib import Path as P
import xml.etree.ElementTree as ET
import re
import subprocess
import sys
for mod in ['app','wearos','tv']:
 g=P(mod+'/build.gradle.kts').read_text()
 assert 'namespace = "com.music.bitchord' in g
 assert 'applicationId = "io.github.sanketh2o11.rechord' in g,mod
 for p in P(mod+'/src/main/res').glob('values*/*.xml'):
  for e in ET.parse(p).getroot().findall('string'):
   assert 'bitchord' not in ''.join(e.itertext()).lower(),(p,e.get('name'))
subprocess.run([sys.executable, '-I', 'tools/rebrand.py', '--check'], check=True)
assert 'Sanketh2o11/ReChord/releases/latest' in next(P('app/src').rglob('AppUpdateChecker.kt')).read_text()
assert P('docs/rechord-banner.png').is_file()
# Home uses Compose resources, not the similarly named Android drawable.
mark = next(ET.parse('docs/rechord.svg').iter('{http://www.w3.org/2000/svg}path')).attrib['d']
assert mark.startswith('M48 214'), 'Expected the ribbon and equalizer mark'
for asset in ['app/src/main/res/drawable/ic_launcher_foreground.xml',
              'wearos/src/main/res/drawable/ic_launcher_foreground.xml',
              'app/src/main/res/drawable/ic_notification_logo.xml',
              'web/app/public/favicon.svg', 'web/app/src/assets/logo-mark.svg',
              'sharedUi/src/commonMain/composeResources/drawable/ic_logo.xml',
              'app/src/main/res/drawable/ic_logo.xml', 'wearos/src/main/res/drawable/ic_logo.xml',
              'wearos/src/main/res/drawable/ic_notification.xml',
              'app/src/main/assets/Logo.svg', 'app/src/main/assets/LogoTransparent.svg']:
    assert any(mark in node.attrib.values() for node in ET.parse(asset).findall('.//{*}path')), asset
print('PASS Android identity, strings, update feed, banner and logo paths')
# A paired phone's identity and encrypted secrets are local to its Keystore.
rules = P('app/src/main/res/xml')
legacy = ET.parse(rules/'backup_rules.xml').getroot()
modern = ET.parse(rules/'data_extraction_rules.xml').getroot()
errors = []
for policy in (legacy, modern.find('cloud-backup'), modern.find('device-transfer')):
    for store in ('bitchord_connect', 'bitchord_connect_secure'):
        if policy.find(f"exclude[@domain='sharedpref'][@path='{store}.xml']") is None:
            errors.append(f'{policy.tag} includes {store}')
tv_release = P('tv/build.gradle.kts').read_text().split('buildTypes {', 1)[1].split('release {', 1)[1].split('benchmark {', 1)[0]
if not re.search(r'^\s*signingConfig = signingConfigs\.findByName\("release"\)\s*$', tv_release, re.M):
    errors.append('TV release must stay unsigned without production keys')
assert not errors, errors
print('PASS Connect backup exclusions and TV release signing policy')
