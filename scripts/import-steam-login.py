from pathlib import Path
import re, xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]
src=root.parent/'Monica-main/Monica for Android/app/src/main'
file=src/'java/takagi/ru/monica/steam/service/SteamLoginImportService.kt'
content=file.read_text(encoding='utf-8-sig').replace('takagi.ru.monica','ru.monica.wear').replace('Monica Android','Monica Wear')
target=root/'app/src/main/java/ru/monica/wear/steam/service/SteamLoginImportService.kt'
target.parent.mkdir(parents=True,exist_ok=True)
target.write_text(content,encoding='utf-8')
names=set(re.findall(r'R.string.(\w+)',content))
for locale in ['values','values-zh-rCN']:
    resources=ET.Element('resources')
    found=set()
    for xml in (src/'res'/locale).glob('*.xml'):
        for item in ET.parse(xml).getroot():
            if item.get('name') in names:
                resources.append(item); found.add(item.get('name'))
    if locale=='values' and found!=names: raise RuntimeError('Missing resources: '+str(names-found))
    out=root/'app/src/main/res'/locale/'steam_login.xml'
    out.parent.mkdir(parents=True,exist_ok=True)
    ET.ElementTree(resources).write(out,encoding='utf-8',xml_declaration=True)
print('Steam login and',len(names),'localised messages copied')
