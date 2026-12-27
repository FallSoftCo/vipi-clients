"""Registry of individually hand-crafted Horizon v6 place scenes (1-by-1 pipeline)."""

from __future__ import annotations

from collections.abc import Callable
from typing import Any

from horizon_v4.places.ae_dubai import build_dubai
from horizon_v4.places.ar_buenos_aires import build_buenos_aires
from horizon_v4.places.ar_buenos_aires_palermo import build_palermo
from horizon_v4.places.ar_buenos_aires_san_telmo import build_san_telmo
from horizon_v4.places.at_vienna import build_vienna
from horizon_v4.places.au_sydney_manly_beachfront import build_manly
from horizon_v4.places.br_rio import build_rio
from horizon_v4.places.br_rio_ipanema import build_ipanema
from horizon_v4.places.br_rio_santa_teresa import build_santa_teresa
from horizon_v4.places.ca_montreal import build_montreal
from horizon_v4.places.cl_patagonia import build_patagonia
from horizon_v4.places.co_medellin import build_medellin
from horizon_v4.places.cz_prague import build_prague
from horizon_v4.places.de_berlin import build_berlin
from horizon_v4.places.de_berlin_kreuzberg import build_kreuzberg
from horizon_v4.places.de_berlin_mitte import build_mitte
from horizon_v4.places.de_berlin_prenzlauer_berg import build_prenzlauer_berg
from horizon_v4.places.dk_copenhagen import build_copenhagen
from horizon_v4.places.eg_cairo import build_cairo
from horizon_v4.places.eg_cairo_islamic_cairo import build_islamic_cairo
from horizon_v4.places.eg_cairo_zamalek import build_zamalek
from horizon_v4.places.es_barcelona import build_barcelona
from horizon_v4.places.es_barcelona_eixample import build_eixample
from horizon_v4.places.es_barcelona_gothic import build_gothic
from horizon_v4.places.es_barcelona_gracia import build_gracia
from horizon_v4.places.fr_paris import build_paris
from horizon_v4.places.fr_paris_canal_saint_martin import build_canal_saint_martin
from horizon_v4.places.fr_paris_latin_quarter import build_latin_quarter
from horizon_v4.places.fr_paris_le_marais import build_le_marais
from horizon_v4.places.fr_paris_montmartre import build_montmartre
from horizon_v4.places.fr_paris_montmartre_abbesses import build_abbesses
from horizon_v4.places.fr_paris_saint_germain import build_saint_germain
from horizon_v4.places.fr_provence import build_provence
from horizon_v4.places.fr_provence_gordes import build_gordes
from horizon_v4.places.gb_cotswolds import build_cotswolds
from horizon_v4.places.gb_cotswolds_bibury import build_bibury
from horizon_v4.places.gb_london import build_london
from horizon_v4.places.gb_london_camden import build_camden
from horizon_v4.places.gb_london_greenwich import build_greenwich
from horizon_v4.places.gb_london_hackney import build_hackney
from horizon_v4.places.gb_london_hackney_shoreditch import build_shoreditch
from horizon_v4.places.gb_london_kensington import build_kensington
from horizon_v4.places.gb_london_kensington_notting_hill import build_notting_hill
from horizon_v4.places.gb_london_southwark import build_southwark
from horizon_v4.places.gb_london_westminster import build_westminster
from horizon_v4.places.gb_scottish_highlands import build_scottish_highlands
from horizon_v4.places.gb_scottish_highlands_skye import build_skye
from horizon_v4.places.gr_cyclades import build_cyclades
from horizon_v4.places.gr_cyclades_oia import build_oia
from horizon_v4.places.hk_hong_kong import build_hong_kong
from horizon_v4.places.id_bali import build_bali
from horizon_v4.places.id_bali_canggu import build_canggu
from horizon_v4.places.id_bali_uluwatu import build_uluwatu
from horizon_v4.places.ie_dublin import build_dublin
from horizon_v4.places.il_jerusalem import build_jerusalem
from horizon_v4.places.in_jaipur import build_jaipur
from horizon_v4.places.in_jaipur_pink_city import build_pink_city
from horizon_v4.places.in_kerala import build_kerala
from horizon_v4.places.in_kerala_alleppey import build_alleppey
from horizon_v4.places.in_kerala_munnar import build_munnar
from horizon_v4.places.in_mumbai import build_mumbai
from horizon_v4.places.in_mumbai_bandra import build_bandra
from horizon_v4.places.in_mumbai_colaba import build_colaba
from horizon_v4.places.is_reykjavik import build_reykjavik
from horizon_v4.places.jo_wadi_rum import build_wadi_rum
from horizon_v4.places.jp_hokkaido import build_hokkaido
from horizon_v4.places.jp_hokkaido_furano import build_furano
from horizon_v4.places.jp_hokkaido_niseko import build_niseko
from horizon_v4.places.jp_hokkaido_sapporo import build_sapporo
from horizon_v4.places.jp_kyoto import build_kyoto
from horizon_v4.places.jp_kyoto_arashiyama import build_arashiyama
from horizon_v4.places.jp_kyoto_higashiyama import build_higashiyama
from horizon_v4.places.jp_kyoto_nakagyo import build_nakagyo
from horizon_v4.places.jp_tokyo import build_tokyo
from horizon_v4.places.jp_tokyo_minato import build_minato
from horizon_v4.places.jp_tokyo_setagaya import build_setagaya
from horizon_v4.places.jp_tokyo_setagaya_shimokitazawa import build_shimokitazawa
from horizon_v4.places.jp_tokyo_shibuya import build_shibuya
from horizon_v4.places.jp_tokyo_shibuya_daikanyama import build_daikanyama
from horizon_v4.places.jp_tokyo_shibuya_harajuku import build_harajuku
from horizon_v4.places.jp_tokyo_shinjuku import build_shinjuku
from horizon_v4.places.jp_tokyo_taito import build_taito
from horizon_v4.places.jp_tokyo_taito_asakusa import build_asakusa
from horizon_v4.places.jp_tokyo_taito_yanaka import build_yanaka
from horizon_v4.places.kr_seoul import build_seoul
from horizon_v4.places.kr_seoul_euljiro import build_euljiro
from horizon_v4.places.kr_seoul_gangnam import build_gangnam
from horizon_v4.places.kr_seoul_jongno import build_jongno
from horizon_v4.places.kr_seoul_jongno_bukchon import build_bukchon
from horizon_v4.places.kr_seoul_mapo import build_mapo
from horizon_v4.places.np_kathmandu import build_kathmandu
from horizon_v4.places.ph_palawan import build_palawan
from horizon_v4.places.sg_singapore import build_singapore
from horizon_v4.places.sg_singapore_katong import build_katong
from horizon_v4.places.sg_singapore_marina_bay import build_marina_bay
from horizon_v4.places.sg_singapore_tiong_bahru import build_tiong_bahru
from horizon_v4.places.th_chiang_mai import build_chiang_mai
from horizon_v4.places.th_chiang_mai_nimman import build_nimman
from horizon_v4.places.th_chiang_mai_old_city import build_old_city
from horizon_v4.places.tw_taipei import build_taipei
from horizon_v4.places.vn_hanoi import build_hanoi
from horizon_v4.places.au_sydney import build_sydney
from horizon_v4.places.au_sydney_bondi import build_bondi
from horizon_v4.places.au_sydney_circular_quay import build_circular_quay
from horizon_v4.places.au_sydney_manly import build_manly_corso
from horizon_v4.places.au_sydney_newtown import build_newtown
from horizon_v4.places.au_sydney_surry_hills import build_surry_hills
from horizon_v4.places.nz_queenstown import build_queenstown
from horizon_v4.places.nz_queenstown_arrowtown import build_arrowtown
from horizon_v4.places.nz_queenstown_milford import build_milford
from horizon_v4.places.it_rome import build_rome
from horizon_v4.places.it_rome_centro_storico import build_centro_storico
from horizon_v4.places.it_rome_trastevere import build_trastevere
from horizon_v4.places.it_tuscany import build_tuscany
from horizon_v4.places.it_tuscany_florence import build_florence
from horizon_v4.places.it_tuscany_siena import build_siena
from horizon_v4.places.it_tuscany_val_dorcia import build_val_dorcia
from horizon_v4.places.nl_amsterdam import build_amsterdam
from horizon_v4.places.nl_amsterdam_canal_ring import build_canal_ring
from horizon_v4.places.nl_amsterdam_jordaan import build_jordaan
from horizon_v4.places.no_western_fjords import build_western_fjords
from horizon_v4.places.no_western_fjords_bergen import build_bergen
from horizon_v4.places.no_western_fjords_flam import build_flam
from horizon_v4.places.pt_lisbon import build_lisbon
from horizon_v4.places.pt_lisbon_bairro_alto import build_bairro_alto
from horizon_v4.places.pt_lisbon_baixa import build_baixa
from horizon_v4.places.pt_lisbon_belem import build_belem
from horizon_v4.places.se_stockholm import build_stockholm
from horizon_v4.places.tr_istanbul import build_istanbul
from horizon_v4.places.tr_istanbul_beyoglu import build_beyoglu
from horizon_v4.places.tr_istanbul_karakoy import build_karakoy
from horizon_v4.places.tr_istanbul_sultanahmet import build_sultanahmet
from horizon_v4.places.ca_montreal_mile_end import build_mile_end
from horizon_v4.places.ca_montreal_old_port import build_old_port
from horizon_v4.places.ca_vancouver import build_vancouver
from horizon_v4.places.ca_vancouver_gastown import build_gastown
from horizon_v4.places.ca_vancouver_kitsilano import build_kitsilano
from horizon_v4.places.ch_bernese_oberland import build_bernese_oberland
from horizon_v4.places.ch_bernese_oberland_grindelwald import build_grindelwald
from horizon_v4.places.ch_bernese_oberland_interlaken import build_interlaken
from horizon_v4.places.ch_bernese_oberland_lauterbrunnen import build_lauterbrunnen
from horizon_v4.places.id_bali_ubud import build_ubud
from horizon_v4.places.jp_kyoto_higashiyama_gion import build_gion
from horizon_v4.places.ke_nairobi_rift import build_nairobi_rift
from horizon_v4.places.ke_nairobi_rift_nairobi import build_nairobi
from horizon_v4.places.ma_marrakech import build_marrakech as build_marrakech_city
from horizon_v4.places.ma_marrakech_gueliz import build_gueliz
from horizon_v4.places.ma_marrakech_medina import build_medina
from horizon_v4.places.ma_marrakech_medina_jemaa import build_marrakech
from horizon_v4.places.mx_cdmx import build_cdmx
from horizon_v4.places.mx_coyoacan import build_coyoacan
from horizon_v4.places.mx_roma_norte import build_roma_norte
from horizon_v4.places.mx_oaxaca import build_oaxaca
from horizon_v4.places.mx_oaxaca_jalatlaco import build_jalatlaco
from horizon_v4.places.pe_sacred_valley import build_sacred_valley
from horizon_v4.places.pe_sacred_valley_cusco import build_cusco
from horizon_v4.places.pe_sacred_valley_ollantaytambo import build_ollantaytambo
from horizon_v4.places.pt_lisbon_alfama import build_alfama
from horizon_v4.places.us_austin import build_austin
from horizon_v4.places.us_austin_south_congress import build_south_congress
from horizon_v4.places.us_boston import build_boston
from horizon_v4.places.us_boston_beacon_hill import build_beacon_hill
from horizon_v4.places.us_boston_cambridge import build_cambridge
from horizon_v4.places.us_chicago import build_chicago
from horizon_v4.places.us_chicago_lincoln_park import build_lincoln_park
from horizon_v4.places.us_chicago_loop import build_loop
from horizon_v4.places.us_chicago_wicker_park import build_wicker_park
from horizon_v4.places.us_denver import build_denver
from horizon_v4.places.us_denver_boulder import build_boulder
from horizon_v4.places.us_honolulu import build_honolulu
from horizon_v4.places.us_la import build_la
from horizon_v4.places.us_la_downtown import build_la_downtown
from horizon_v4.places.us_la_santa_monica import build_santa_monica
from horizon_v4.places.us_la_silver_lake import build_silver_lake
from horizon_v4.places.us_la_venice import build_venice
from horizon_v4.places.us_miami import build_miami
from horizon_v4.places.us_miami_south_beach import build_south_beach
from horizon_v4.places.us_miami_wynwood import build_wynwood
from horizon_v4.places.us_napa_valley import build_napa_valley
from horizon_v4.places.us_nyc import build_nyc
from horizon_v4.places.us_nyc_bronx import build_bronx
from horizon_v4.places.us_nyc_bronx_riverdale import build_riverdale
from horizon_v4.places.us_nyc_brooklyn import build_brooklyn
from horizon_v4.places.us_nyc_brooklyn_bushwick import build_bushwick
from horizon_v4.places.us_nyc_brooklyn_dumbo import build_dumbo
from horizon_v4.places.us_nyc_brooklyn_greenpoint import build_greenpoint
from horizon_v4.places.us_nyc_manhattan import build_manhattan
from horizon_v4.places.us_nyc_manhattan_chinatown import build_chinatown
from horizon_v4.places.us_nyc_manhattan_harlem import build_harlem
from horizon_v4.places.us_nyc_manhattan_soho import build_soho
from horizon_v4.places.us_nyc_manhattan_upper_west import build_upper_west
from horizon_v4.places.us_nyc_manhattan_west_village import build_west_village
from horizon_v4.places.us_nyc_queens import build_queens
from horizon_v4.places.us_nyc_queens_astoria import build_astoria
from horizon_v4.places.us_nyc_queens_flushing import build_flushing
from horizon_v4.places.us_nyc_queens_lic import build_lic
from horizon_v4.places.us_nyc_staten_island import build_staten_island
from horizon_v4.places.us_nyc_staten_island_st_george import build_st_george
from horizon_v4.places.us_portland import build_portland
from horizon_v4.places.us_portland_hawthorne import build_hawthorne
from horizon_v4.places.us_santa_fe import build_santa_fe
from horizon_v4.places.us_seattle import build_seattle
from horizon_v4.places.us_seattle_ballard import build_ballard
from horizon_v4.places.us_seattle_capitol_hill import build_capitol_hill
from horizon_v4.places.us_sf import build_sf
from horizon_v4.places.us_sf_haight import build_haight
from horizon_v4.places.us_sf_hayes_valley import build_hayes_valley
from horizon_v4.places.us_sf_marina import build_marina
from horizon_v4.places.us_sf_mission import build_mission
from horizon_v4.places.us_sf_mission_valencia import build_valencia
from horizon_v4.places.us_sf_north_beach import build_north_beach
from horizon_v4.places.us_sf_sunset import build_sunset
from horizon_v4.places.us_vermont import build_vermont
from horizon_v4.places.us_vermont_woodstock import build_woodstock
from horizon_v4.places.us_nyc_brooklyn_park_slope import build_park_slope
from horizon_v4.places.us_nyc_brooklyn_williamsburg import build_williamsburg
from horizon_v4.places.us_nyc_manhattan_midtown import build_midtown
from horizon_v4.places.us_vermont_stowe import build_stowe
from horizon_v4.places.za_cape_town import build_cape_town
from horizon_v4.places.za_cape_town_bo_kaap import build_bo_kaap
from horizon_v4.places.za_cape_town_camps_bay import build_camps_bay

PLACE_BUILDERS: list[Callable[[], dict[str, Any]]] = [
    build_williamsburg,
    build_midtown,
    build_park_slope,
    build_lauterbrunnen,
    build_marrakech,
    build_gion,
    build_manly,
    build_stowe,
    build_alfama,
    build_ubud,
    build_montreal,
    build_mile_end,
    build_old_port,
    build_vancouver,
    build_gastown,
    build_kitsilano,
    build_cdmx,
    build_coyoacan,
    build_roma_norte,
    build_oaxaca,
    build_jalatlaco,
    build_austin,
    build_south_congress,
    build_boston,
    build_beacon_hill,
    build_cambridge,
    build_chicago,
    build_lincoln_park,
    build_loop,
    build_wicker_park,
    build_denver,
    build_boulder,
    build_honolulu,
    build_la,
    build_la_downtown,
    build_santa_monica,
    build_silver_lake,
    build_venice,
    build_miami,
    build_south_beach,
    build_wynwood,
    build_napa_valley,
    build_nyc,
    build_bronx,
]

# Regional/overflow shard 02 (#045+): keeps core place-scenes-v1.json.gz frozen at 44 scenes.
SHARD_02_BUILDERS: list[Callable[[], dict[str, Any]]] = [
    build_riverdale,
    build_brooklyn,
    build_bushwick,
    build_dumbo,
    build_greenpoint,
    build_manhattan,
    build_chinatown,
    build_harlem,
    build_soho,
    build_upper_west,
    build_west_village,
    build_queens,
    build_astoria,
    build_flushing,
    build_lic,
    build_staten_island,
    build_st_george,
    build_portland,
    build_hawthorne,
    build_santa_fe,
    build_seattle,
    build_ballard,
    build_capitol_hill,
    build_sf,
    build_haight,
    build_hayes_valley,
    build_marina,
    build_mission,
    build_valencia,
    build_north_beach,
    build_sunset,
    build_vermont,
    build_woodstock,
    build_buenos_aires,
    build_palermo,
    build_san_telmo,
    build_rio,
    build_ipanema,
    build_santa_teresa,
    build_patagonia,
    build_medellin,
]

# Shard 03 opens cleanly once shard-02 sealed at 41 scenes (730,449 B / 819,200 B, 89.2%).
SHARD_03_BUILDERS: list[Callable[[], dict[str, Any]]] = [
    build_sacred_valley,
    build_cusco,
    build_ollantaytambo,
    build_vienna,
    build_bernese_oberland,
    build_grindelwald,
    build_interlaken,
    build_prague,
    build_berlin,
    build_kreuzberg,
    build_mitte,
    build_prenzlauer_berg,
    build_copenhagen,
    build_barcelona,
    build_eixample,
    build_gothic,
    build_gracia,
    build_paris,
    build_canal_saint_martin,
    build_latin_quarter,
    build_le_marais,
    build_montmartre,
    build_abbesses,
    build_saint_germain,
    build_provence,
    build_gordes,
    build_cotswolds,
    build_bibury,
    build_london,
    build_camden,
    build_greenwich,
    build_hackney,
    build_shoreditch,
    build_kensington,
    build_notting_hill,
    build_southwark,
    build_westminster,
    build_scottish_highlands,
    build_skye,
    build_cyclades,
    build_oia,
    build_dublin,
    build_reykjavik,
    build_rome,
    build_centro_storico,
    build_trastevere,
    build_tuscany,
    build_florence,
    build_siena,
    build_val_dorcia,
]

# Shard 04 opens cleanly once shard-03 sealed at 50 scenes (737,765 B / 819,200 B, 90.1%).
SHARD_04_BUILDERS: list[Callable[[], dict[str, Any]]] = [
    build_amsterdam,
    build_canal_ring,
    build_jordaan,
    build_western_fjords,
    build_bergen,
    build_flam,
    build_lisbon,
    build_bairro_alto,
    build_baixa,
    build_belem,
    build_stockholm,
    build_istanbul,
    build_beyoglu,
    build_karakoy,
    build_sultanahmet,
    build_dubai,
    build_cairo,
    build_islamic_cairo,
    build_zamalek,
    build_jerusalem,
    build_wadi_rum,
    build_nairobi_rift,
    build_nairobi,
    build_marrakech_city,
    build_gueliz,
    build_medina,
    build_cape_town,
    build_bo_kaap,
    build_camps_bay,
    build_hong_kong,
    build_bali,
    build_canggu,
    build_uluwatu,
    build_jaipur,
    build_pink_city,
    build_kerala,
    build_alleppey,
    build_munnar,
    build_mumbai,
    build_bandra,
    build_colaba,
    build_hokkaido,
    build_furano,
    build_niseko,
    build_sapporo,
    build_kyoto,
    build_arashiyama,
    build_higashiyama,
    build_nakagyo,
    build_tokyo,
    build_minato,
]

# Shard 05 opens cleanly once shard-04 sealed at 51 scenes (727,196 B / 819,200 B, 88.8%).
SHARD_05_BUILDERS: list[Callable[[], dict[str, Any]]] = [
    build_setagaya,
    build_shimokitazawa,
    build_shibuya,
    build_daikanyama,
    build_harajuku,
    build_shinjuku,
    build_taito,
    build_asakusa,
    build_yanaka,
    build_seoul,
    build_euljiro,
    build_gangnam,
    build_jongno,
    build_bukchon,
    build_mapo,
    build_kathmandu,
    build_palawan,
    build_singapore,
    build_katong,
    build_marina_bay,
    build_tiong_bahru,
    build_chiang_mai,
    build_nimman,
    build_old_city,
    build_taipei,
    build_hanoi,
    build_sydney,
    build_bondi,
    build_circular_quay,
    build_manly_corso,
    build_newtown,
    build_surry_hills,
    build_queenstown,
    build_arrowtown,
    build_milford,
]
