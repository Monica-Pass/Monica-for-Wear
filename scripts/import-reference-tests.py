"""Copy pure behavior tests from the read-only Android reference, never UI source guards."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
source=root.parent/'Monica-main/Monica for Android/app/src/test/java/takagi/ru/monica/steam'
dest=root/'app/src/test/java/ru/monica/wear/steam'
dest.mkdir(parents=True,exist_ok=True)
for name in ['SteamCoreAlgorithmsTest','SteamMarketFeesTest','SteamBatchPricingTest','SteamMarketBulkActionsTest','SteamInventoryMarketParserTest','SteamQrChallengeParserTest','SteamMaFileParserTest','SteamSessionRefreshServiceTest']:
    text=(source/(name+'.kt')).read_text(encoding='utf-8').replace('takagi.ru.monica','ru.monica.wear')
    (dest/(name+'.kt')).write_text(text,encoding='utf-8')
