"""Copy only implementation sources from the user's read-only Android reference.
All output paths are descendants of this Wear project. Never run Android builds.
"""
import shutil
from pathlib import Path
root=Path(__file__).resolve().parents[1]
reference=root.parent/'Monica-main/Monica for Android'
native=root/'native'
(native/'transport').mkdir(parents=True,exist_ok=True)
for name in ['Cargo.toml','Cargo.lock','src']:
    source=reference/'rust-lan-sync'/name
    destination=native/'transport'/name
    if source.is_dir(): shutil.copytree(source,destination,dirs_exist_ok=True)
    else: shutil.copyfile(source,destination)
steam=reference/'app/src/main/java/takagi/ru/monica/steam'
target=root/'app/src/main/java/ru/monica/wear/steam'
for directory in ['network','core','market','importer']:
    for source in (steam/directory).glob('*.kt'):
        output=target/directory/source.name
        output.parent.mkdir(parents=True,exist_ok=True)
        output.write_text(source.read_text(encoding='utf-8-sig').replace('takagi.ru.monica.steam','ru.monica.wear.steam'),encoding='utf-8')
account=(steam/'data/SteamAccountEntity.kt').read_text(encoding='utf-8-sig')
account=account[account.index('data class SteamAccount('):]
output=target/'data/SteamAccount.kt'
output.parent.mkdir(parents=True,exist_ok=True)
output.write_text('package ru.monica.wear.steam.data\n\nimport kotlinx.serialization.Serializable\n\n@Serializable\n'+account,encoding='utf-8')
shutil.copyfile(reference/'LICENSE',root/'LICENSE.android-reference')
print('Copied Android LAN transport and Steam protocol sources into Wear project.')
