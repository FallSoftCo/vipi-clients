package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonPackGradient
import co.fallsoft.vipi.horizon.HorizonPackPrimitive
import co.fallsoft.vipi.horizon.HorizonPlaceScene
import co.fallsoft.vipi.horizon.HorizonPlaceSceneStore
import co.fallsoft.vipi.horizon.HorizonSkyPhase
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.Paint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reusable parameterized master proof renderer for ANY Horizon v6.1+ 1-by-1 crafted place scene.
 * Invoke via: -Dvipi.placeSceneId=us/nyc/manhattan/midtown
 * -Dvipi.proofOut=/abs/path/biome_002_midtown_master_proof.png -Dvipi.title="002 · New York City ·
 * Manhattan · Midtown"
 * -Dvipi.friends="red_fox:0.32:44:64:true,shiba_inu:0.62:46:62:false,tuxedo_cat:0.86:42:58:false"
 */
class HorizonPlaceSceneMasterProofRenderer {
    private val outputDir =
        File("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")
    private val store by lazy { HorizonPlaceSceneStore.DEFAULT }

    @Test
    fun render221Milford() =
        renderNamed(
            "nz/queenstown/milford",
            "biome_221_milford_v62_master_proof.png",
            "221 · New Zealand · Milford Sound (v6.2 · shard-05 · FINALE 221/221!)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:60:580:520:Crop A · Ranger Shelter & Silver Fern,twi:620:0:940:540:Crop B · Mitre Peak & Mirror Fjord,gh:1380:60:720:460:Crop C · Stirling Falls & Boat,twi:1840:120:560:460:Crop D · Moss Boulders & Ferns",
        )

    @Test
    fun render220Arrowtown() =
        renderNamed(
            "nz/queenstown/arrowtown",
            "biome_220_arrowtown_v62_master_proof.png",
            "220 · New Zealand · Queenstown · Arrowtown (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:840:560:Crop A · Gold-Rush Timber Cottages,twi:740:0:940:560:Crop B · Autumn Hills & Arrow River,gh:720:200:540:360:Crop C · Footbridge & Miners Props,twi:1720:40:680:560:Crop D · Otago Schist Miners Hut",
        )

    @Test
    fun render219Queenstown() =
        renderNamed(
            "nz/queenstown",
            "biome_219_queenstown_v62_master_proof.png",
            "219 · New Zealand · Queenstown (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Cedar Alpine Lodge & Hearth,twi:680:0:1040:540:Crop B · The Remarkables & Earnslaw,gh:980:220:540:300:Crop C · TSS Earnslaw Steamship,twi:1780:40:620:560:Crop D · East Lodge & Autumn Poplars",
        )

    @Test
    fun render218SurryHills() =
        renderNamed(
            "au/sydney/surry_hills",
            "biome_218_surry_hills_v62_master_proof.png",
            "218 · Australia · Sydney · Surry Hills (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Espresso Corner & Filigree,twi:680:40:960:540:Crop B · Rose & Cream Terraces,gh:420:100:540:440:Crop C · Jacaranda Canopy & Petals,twi:1780:40:620:560:Crop D · East Slate Terrace & Café",
        )

    @Test
    fun render217Newtown() =
        renderNamed(
            "au/sydney/newtown",
            "biome_217_newtown_v62_master_proof.png",
            "217 · Australia · Sydney · Newtown (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Terrace Lace & Street Mural,twi:860:20:680:540:Crop B · Cinema Marquee & Neon Blade,gh:460:60:480:460:Crop C · Teal Terrace & Fixie Bike,twi:1780:40:620:560:Crop D · East Brick Mural & Sidewalk",
        )

    @Test
    fun render216Manly() =
        renderNamed(
            "au/sydney/manly",
            "biome_216_manly_v62_master_proof.png",
            "216 · Australia · Sydney · Manly (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Corso Surf Shop & Board,twi:660:40:1080:520:Crop B · Norfolk Pines & Surf Club,gh:540:120:520:420:Crop C · Norfolk Pine & Festoons,twi:1780:40:620:560:Crop D · East Gelato Terrace & Mall",
        )

    @Test
    fun render215CircularQuay() =
        renderNamed(
            "au/sydney/circular_quay",
            "biome_215_circular_quay_v62_master_proof.png",
            "215 · Australia · Sydney · Circular Quay (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Rocks Pub & Lace Balcony,twi:660:60:1080:500:Crop B · Cahill Train & Ferry Wharves,gh:540:140:520:420:Crop C · Jacaranda & Glass Towers,twi:1780:40:620:560:Crop D · East Pub & Blossom Scatter",
        )

    @Test
    fun render214Bondi() =
        renderNamed(
            "au/sydney/bondi",
            "biome_214_bondi_v62_master_proof.png",
            "214 · Australia · Sydney · Bondi (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:720:440:Crop A · Bondi Pavilion & Surfboards,twi:740:140:880:400:Crop B · Surf Flags Umbrellas & Waves,gh:1700:220:680:340:Crop C · Bondi Icebergs Ocean Pool,twi:1500:120:880:440:Crop D · Headland & Foam Splash",
        )

    @Test
    fun render213Sydney() =
        renderNamed(
            "au/sydney",
            "biome_213_sydney_v62_master_proof.png",
            "213 · Australia · Sydney (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:340:60:760:460:Crop A · Harbour Bridge Truss & Pylons,twi:1480:100:680:420:Crop B · Opera House Sail Shells,gh:840:300:460:240:Crop C · Green-Gold Sydney Ferry,twi:360:120:1140:440:Crop D · Full Harbour Twilight Vista",
        )

    @Test
    fun render212Hanoi() =
        renderNamed(
            "vn/hanoi",
            "biome_212_hanoi_v62_master_proof.png",
            "212 · Vietnam · Hanoi (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Mustard Tube House & Stools,twi:660:80:1080:480:Crop B · Turtle Tower & Thê Húc Bridge,gh:680:180:520:360:Crop C · Tháp Rùa & Willows,twi:1780:40:620:560:Crop D · East Colonial House & Lanterns",
        )

    @Test
    fun render211Taipei() =
        renderNamed(
            "tw/taipei",
            "biome_211_taipei_v62_master_proof.png",
            "211 · Taiwan · Taipei (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Arcade Neon & Food Cart,twi:860:0:680:560:Crop B · Taipei 101 & Elephant Mtn,gh:680:160:520:380:Crop C · Festoon Lanterns & Xinyi,twi:1780:40:620:560:Crop D · East Market & Wet Reflections",
        )

    @Test
    fun render210OldCity() =
        renderNamed(
            "th/chiang_mai/old_city",
            "biome_210_old_city_v62_master_proof.png",
            "210 · Thailand · Chiang Mai · Old City (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Old City Lantern Shophouse,twi:660:0:1080:560:Crop B · Tha Phae Gate & Golden Chedi,gh:720:280:420:280:Crop C · Blue Tuk-Tuk & Lotus Moat,twi:1780:40:620:560:Crop D · East Shophouse & Brick Plaza",
        )

    @Test
    fun render209Nimman() =
        renderNamed(
            "th/chiang_mai/nimman",
            "biome_209_nimman_v62_master_proof.png",
            "209 · Thailand · Chiang Mai · Nimman (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Cream Café & Blade Sign,twi:740:60:940:540:Crop B · Festoons Tung & Songthaew,gh:1100:260:460:320:Crop C · Crimson Songthaew Truck,twi:1780:40:620:560:Crop D · Sage Café & Terrazzo Lane",
        )

    @Test
    fun render208ChiangMai() =
        renderNamed(
            "th/chiang_mai",
            "biome_208_chiang_mai_v62_master_proof.png",
            "208 · Thailand · Chiang Mai (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Teak Lanna Sala & Tung Flags,twi:660:0:1080:560:Crop B · Doi Suthep & Yi Peng Lanterns,gh:540:300:640:260:Crop C · Krathong Floats & Ping River,twi:1780:40:620:560:Crop D · East Sala & Chofah Finial",
        )

    @Test
    fun render207TiongBahru() =
        renderNamed(
            "sg/singapore/tiong_bahru",
            "biome_207_tiong_bahru_v62_master_proof.png",
            "207 · Singapore · Tiong Bahru (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:680:560:Crop A · Curved Art Deco & Birdcage,twi:740:40:920:560:Crop B · Market Clock Tower & Arches,gh:640:140:540:420:Crop C · Angsana Blossoms & Porthole,twi:1720:40:680:560:Crop D · East Block & Brick Sidewalk",
        )

    @Test
    fun render206MarinaBay() =
        renderNamed(
            "sg/singapore/marina_bay",
            "biome_206_marina_bay_v62_master_proof.png",
            "206 · Singapore · Marina Bay (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:40:120:640:440:Crop A · Esplanade Twin Domes,twi:700:120:980:460:Crop B · Helix Bridge Coils & Glow,gh:1740:140:560:420:Crop C · Fullerton Heritage Colonnade,twi:980:340:540:260:Crop D · Water Taxi & Teak Bayfront",
        )

    @Test
    fun render205Katong() =
        renderNamed(
            "sg/singapore/katong",
            "biome_205_katong_v62_master_proof.png",
            "205 · Singapore · Katong (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Mint Shophouse & Frangipani,twi:620:40:960:560:Crop B · Coral Buttercup & Sky Row,gh:420:140:540:420:Crop C · Bougainvillea & Majolica Tiles,twi:1780:40:620:560:Crop D · Rose Shophouse & Kopi Table",
        )

    @Test
    fun render204Singapore() =
        renderNamed(
            "sg/singapore",
            "biome_204_singapore_v62_master_proof.png",
            "204 · Singapore (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "twi:360:40:480:520:Crop A · Supertree Grove & Skyway,twi:860:0:680:560:Crop B · Marina Bay Sands & SkyPark,gh:1500:80:660:480:Crop C · ArtScience Lotus & Flyer,twi:1360:340:540:260:Crop D · Bumboat & Teak Esplanade",
        )

    @Test
    fun render203Palawan() =
        renderNamed(
            "ph/palawan",
            "biome_203_palawan_v62_master_proof.png",
            "203 · Philippines · Palawan (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Bahay Kubo & Surfboard,twi:700:20:980:560:Crop B · El Nido Karsts & Bangka Lagoon,gh:520:40:520:440:Crop C · Coconut Palms & Karst Cliffs,twi:1780:40:620:560:Crop D · East Nipa Hut & Coral Sand",
        )

    @Test
    fun render202Kathmandu() =
        renderNamed(
            "np/kathmandu",
            "biome_202_kathmandu_v62_master_proof.png",
            "202 · Nepal · Kathmandu (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Newari Pagoda & Butter Lamps,twi:740:0:920:580:Crop B · Boudhanath Stupa & Himalayas,gh:740:60:520:420:Crop C · Wisdom Eyes & Prayer Flags,twi:1780:40:620:560:Crop D · East Singing-Bowl Shop & Kora",
        )

    @Test
    fun render201Mapo() =
        renderNamed(
            "kr/seoul/mapo",
            "biome_201_mapo_v62_master_proof.png",
            "201 · South Korea · Seoul · Mapo (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Red-Brick Café & Rooftop,twi:740:40:920:560:Crop B · Gyeongui Park & Busking Stage,gh:540:160:520:420:Crop C · Fairy-Lit Zelkova & Ginkgo,twi:1780:40:620:560:Crop D · East Bakery & Oak Boardwalk",
        )

    @Test
    fun render200Bukchon() =
        renderNamed(
            "kr/seoul/jongno/bukchon",
            "biome_200_bukchon_v62_master_proof.png",
            "200 · South Korea · Seoul · Bukchon (v6.2 · shard-05 · MILESTONE 200!)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Hanok Giwa Roof & Kkotdam,twi:740:0:920:580:Crop B · Namsan Tower Vista & Stairs,gh:1380:40:560:560:Crop C · Persimmon Tree & Jangdokdae,twi:1860:40:540:560:Crop D · East Hanok & Silk Lantern",
        )

    @Test
    fun render199Jongno() =
        renderNamed(
            "kr/seoul/jongno",
            "biome_199_jongno_v62_master_proof.png",
            "199 · South Korea · Seoul · Jongno (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Hanok Tea Shop & Lanterns,twi:740:0:920:580:Crop B · Gwanghwamun & Bukhansan,gh:540:200:520:400:Crop C · Haetae Guardian & Palace Wall,twi:1780:40:620:560:Crop D · East Hanok & Pine Planter",
        )

    @Test
    fun render198Gangnam() =
        renderNamed(
            "kr/seoul/gangnam",
            "biome_198_gangnam_v62_master_proof.png",
            "198 · South Korea · Seoul · Gangnam (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Glass Tower & Cyan Edge,twi:740:40:920:560:Crop B · Starfield Library Atrium,gh:540:200:520:400:Crop C · Ginkgo Plaza & Bollards,twi:1800:40:600:560:Crop D · East Flagship Glass Tower",
        )

    @Test
    fun render197Euljiro() =
        renderNamed(
            "kr/seoul/euljiro",
            "biome_197_euljiro_v62_master_proof.png",
            "197 · South Korea · Seoul · Euljiro (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Print Shutter & Nogari Table,twi:740:20:920:580:Crop B · Sewoon Plaza & Festoons,gh:540:220:500:380:Crop C · Under-Deck Arcade & Stools,twi:1780:40:620:560:Crop D · East Hipjiro Bar & Cyan Blade",
        )

    @Test
    fun render196Seoul() =
        renderNamed(
            "kr/seoul",
            "biome_196_seoul_v62_master_proof.png",
            "196 · South Korea · Seoul (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Seoul Café & Ginkgo,twi:740:0:920:580:Crop B · Namsan Tower & Sungnyemun,gh:1380:20:560:540:Crop C · Lotte Tower & Han River,twi:1800:40:600:560:Crop D · East Bakery & Riverwalk",
        )

    @Test
    fun render195Yanaka() =
        renderNamed(
            "jp/tokyo/taito/yanaka",
            "biome_195_yanaka_v62_master_proof.png",
            "195 · Japan · Tokyo · Yanaka (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Showa Machiya & Eave Cat,twi:780:40:840:560:Crop B · Yūyake Dandan Sunset Stairs,gh:1380:40:560:560:Crop C · Momiji Maple & Lanterns,twi:1860:40:540:560:Crop D · East Taiyaki Shop & Alley",
        )

    @Test
    fun render194Asakusa() =
        renderNamed(
            "jp/tokyo/taito/asakusa",
            "biome_194_asakusa_v62_master_proof.png",
            "194 · Japan · Tokyo · Asakusa (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Nakamise Stall & Fans,twi:780:20:840:580:Crop B · Kaminarimon Giant Lantern,gh:480:0:460:520:Crop C · Five-Story Sensō-ji Pagoda,twi:1760:40:640:560:Crop D · East Stall & Skytree Vista",
        )

    @Test
    fun render193Taito() =
        renderNamed(
            "jp/tokyo/taito",
            "biome_193_taito_v62_master_proof.png",
            "193 · Japan · Tokyo · Taito (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Tea Shop & Sakura,twi:740:20:920:580:Crop B · Benten-dō & Skytree Vista,gh:540:260:520:340:Crop C · Lotus Pond & Swan Boat,twi:1760:40:640:560:Crop D · East Tea Shop & Stone Lanterns",
        )

    @Test
    fun render192Shinjuku() =
        renderNamed(
            "jp/tokyo/shinjuku",
            "biome_192_shinjuku_v62_master_proof.png",
            "192 · Japan · Tokyo · Shinjuku (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Neon Canyon & Izakaya Chōchin,twi:780:0:840:580:Crop B · Twin Tochō & Kabukichō Arch,gh:540:200:520:400:Crop C · Lantern Alley & Rain Sheen,twi:1800:40:600:560:Crop D · East Neon Tower & Blade Signs",
        )

    @Test
    fun render191Harajuku() =
        renderNamed(
            "jp/tokyo/shibuya/harajuku",
            "biome_191_harajuku_v62_master_proof.png",
            "191 · Japan · Tokyo · Harajuku (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Crepe Kiosk & Lilac Fashion,twi:740:20:920:580:Crop B · Takeshita Arch & Meiji Torii,gh:540:200:500:400:Crop C · Festoons & Pastel Terrazzo,twi:1760:40:640:560:Crop D · Stationery & Mint Sneaker Shop",
        )

    @Test
    fun render190Daikanyama() =
        renderNamed(
            "jp/tokyo/shibuya/daikanyama",
            "biome_190_daikanyama_v62_master_proof.png",
            "190 · Japan · Tokyo · Daikanyama (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Concrete Boutique & Terrace,twi:740:60:920:540:Crop B · T-Site White Lattice Bookstore,gh:520:140:460:460:Crop C · Zelkova & Ginkgo Courtyard,twi:1760:40:640:560:Crop D · East Design Studio & Boardwalk",
        )

    @Test
    fun render189Shibuya() =
        renderNamed(
            "jp/tokyo/shibuya",
            "biome_189_shibuya_v62_master_proof.png",
            "189 · Japan · Tokyo · Shibuya (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · QFRONT Media & Blade Signs,twi:780:0:840:580:Crop B · Shibuya 109 & Yamanote Train,gh:540:260:480:340:Crop C · Hachikō Statue & Sakura,twi:1800:40:600:560:Crop D · East Screen & Wet Scramble",
        )

    @Test
    fun render188Shimokitazawa() =
        renderNamed(
            "jp/tokyo/setagaya/shimokitazawa",
            "biome_188_shimokitazawa_v62_master_proof.png",
            "188 · Japan · Tokyo · Shimokitazawa (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Vintage Rack & Vinyl Shop,twi:780:40:840:560:Crop B · Coffee Window & Curry Bar,gh:1380:40:560:560:Crop C · East Vinyl & Mamachari,twi:1880:40:520:560:Crop D · East Vintage Boutique",
        )

    @Test
    fun render187Setagaya() =
        renderNamed(
            "jp/tokyo/setagaya",
            "biome_187_setagaya_v62_master_proof.png",
            "187 · Japan · Tokyo · Setagaya (v6.2 · shard-05)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Setagaya House & Vending,twi:780:160:840:440:Crop B · Setagaya Line & Fumikiri,gh:540:60:520:420:Crop C · Denchu Pole & Sparrows,twi:1780:40:620:560:Crop D · East House, Bike & Hydrangeas",
        )

    @Test
    fun render186Minato() =
        renderNamed(
            "jp/tokyo/minato",
            "biome_186_minato_v62_master_proof.png",
            "186 · Japan · Tokyo · Minato (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Glass Atrium & Bronze Canopy,twi:780:0:840:580:Crop B · Tokyo Tower & Mori Skyline,gh:540:200:560:400:Crop C · Ginkgo LEDs & Rain Sheen,twi:1800:40:600:560:Crop D · East Atrium Café Night Glow",
        )

    @Test
    fun render185Tokyo() =
        renderNamed(
            "jp/tokyo",
            "biome_185_tokyo_v62_master_proof.png",
            "185 · Japan · Tokyo (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:600:560:Crop A · Corner Block & Vending Machine,twi:780:0:840:580:Crop B · Tokyo Tower & Zōjō-ji Gate,gh:540:200:520:400:Crop C · Sakura Tree & Tenji Sidewalk,twi:1800:40:600:560:Crop D · Konbini & Blade Sign",
        )

    @Test
    fun render184Nakagyo() =
        renderNamed(
            "jp/kyoto/nakagyo",
            "biome_184_nakagyo_v62_master_proof.png",
            "184 · Japan · Kyoto · Nakagyo (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Pontocho Yuka Deck & Lanterns,twi:660:0:1040:580:Crop B · Sanjō Bridge & Higashiyama,gh:840:260:720:340:Crop C · Kamo River Stepping Turtles,twi:1720:40:680:560:Crop D · East Yuka House & Willow",
        )

    @Test
    fun render183Higashiyama() =
        renderNamed(
            "jp/kyoto/higashiyama",
            "biome_183_higashiyama_v62_master_proof.png",
            "183 · Japan · Kyoto · Higashiyama (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Machiya Townhouses & Noren,twi:660:0:1040:580:Crop B · Yasaka Pagoda (Hōkan-ji),gh:840:260:720:340:Crop C · Ninenzaka Stone Steps & Lanterns,twi:1720:40:680:560:Crop D · East Tea Shop & Maples",
        )

    @Test
    fun render182Arashiyama() =
        renderNamed(
            "jp/kyoto/arashiyama",
            "biome_182_arashiyama_v62_master_proof.png",
            "182 · Japan · Kyoto · Arashiyama (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · West Bamboo Grove & Fence,twi:660:0:1040:580:Crop B · Togetsukyō Bridge & Autumn Hills,gh:840:260:720:340:Crop C · Yakatabune Boat & Reflections,twi:1720:40:680:560:Crop D · East Bamboo Grove & Lanterns",
        )

    @Test
    fun render181Kyoto() =
        renderNamed(
            "jp/kyoto",
            "biome_181_kyoto_v62_master_proof.png",
            "181 · Japan · Kyoto (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Momiji Maples & Stone Lantern,twi:660:0:1040:580:Crop B · Kinkaku-ji Golden Pavilion,gh:840:260:720:340:Crop C · Mirror Pond Reflection & Koi,twi:1720:40:680:560:Crop D · East Autumn Maples & Fence",
        )

    @Test
    fun render180Sapporo() =
        renderNamed(
            "jp/hokkaido/sapporo",
            "biome_180_sapporo_v62_master_proof.png",
            "180 · Japan · Hokkaido · Sapporo (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Sapporo Clock Tower,twi:660:0:1040:580:Crop B · Odori Park TV Tower,gh:840:260:720:340:Crop C · City Tramway & Snow Rails,twi:1720:40:680:560:Crop D · Susukino Ramen & Chōchin",
        )

    @Test
    fun render179Niseko() =
        renderNamed(
            "jp/hokkaido/niseko",
            "biome_179_niseko_v62_master_proof.png",
            "179 · Japan · Hokkaido · Niseko (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Ski Chalet & Chōchin Lanterns,twi:660:0:1040:580:Crop B · Mount Yōtei Powder & Gondola,gh:840:260:720:340:Crop C · Powder Snow Lane & Glow,twi:1720:40:680:560:Crop D · East Chalet & Snow Spruces",
        )

    @Test
    fun render178Furano() =
        renderNamed(
            "jp/hokkaido/furano",
            "biome_178_furano_v62_master_proof.png",
            "178 · Japan · Hokkaido · Furano (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Cedar Farm Barn & Birches,twi:660:0:1040:580:Crop B · Daisetsuzan & Lavender Hills,gh:840:260:720:340:Crop C · Rainbow Furrows & Planters,twi:1720:40:680:560:Crop D · Lavender Soft-Serve Kiosk",
        )

    @Test
    fun render177Hokkaido() =
        renderNamed(
            "jp/hokkaido",
            "biome_177_hokkaido_v62_master_proof.png",
            "177 · Japan · Hokkaido (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Dairy Barn Silo & Birches,twi:660:0:1040:580:Crop B · Mount Yōtei Alpenglow & Cranes,gh:840:260:720:340:Crop C · Lake Tōya Reflection & Boat,twi:1720:40:680:560:Crop D · East Timber Lodge & Spruces",
        )

    @Test
    fun render176Colaba() =
        renderNamed(
            "in/mumbai/colaba",
            "biome_176_colaba_v62_master_proof.png",
            "176 · India · Mumbai · Colaba (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Irani Café & Kaali-Peeli Taxi,twi:660:0:1040:580:Crop B · Gateway of India & Taj Dome,gh:840:260:720:340:Crop C · Apollo Bunder Plaza & Bollards,twi:1720:40:680:560:Crop D · Taj Mahal Palace & East Café",
        )

    @Test
    fun render175Bandra() =
        renderNamed(
            "in/mumbai/bandra",
            "biome_175_bandra_v62_master_proof.png",
            "175 · India · Mumbai · Bandra (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Ranwar Cottage & Gulmohar,twi:660:0:1040:580:Crop B · Bandra-Worli Sea Link Pylons,gh:840:260:720:340:Crop C · Bandstand Benches & Bay Glow,twi:1720:40:680:560:Crop D · East Cottage & Mural",
        )

    @Test
    fun render174Mumbai() =
        renderNamed(
            "in/mumbai",
            "biome_174_mumbai_v62_master_proof.png",
            "174 · India · Mumbai (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Art Deco Block & Palms,twi:660:0:1040:580:Crop B · Queen's Necklace & Back Bay,gh:840:260:720:340:Crop C · Kaali-Peeli Taxi & Tetrapods,twi:1720:40:680:560:Crop D · East Art Deco & Cart",
        )

    @Test
    fun render173Munnar() =
        renderNamed(
            "in/kerala/munnar",
            "biome_173_munnar_v62_master_proof.png",
            "173 · India · Kerala · Munnar (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Tea Bungalow & Silver Oaks,twi:660:0:1040:580:Crop B · Western Ghats & Tea Contours,gh:840:260:720:340:Crop C · Tea Baskets & Neelakurinji,twi:1720:40:680:560:Crop D · East Bungalow & Mist",
        )

    @Test
    fun render172Alleppey() =
        renderNamed(
            "in/kerala/alleppey",
            "biome_172_alleppey_v62_master_proof.png",
            "172 · India · Kerala · Alleppey (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Pastel Malabar Canal Villas,twi:660:0:1040:580:Crop B · Arched Bridge & Kettuvallam,gh:840:260:720:340:Crop C · Lotus Pads & Teak Boardwalk,twi:1720:40:680:560:Crop D · East Canal Villas & Palms",
        )

    @Test
    fun render171Kerala() =
        renderNamed(
            "in/kerala",
            "biome_171_kerala_v62_master_proof.png",
            "171 · India · Kerala (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Malabar Cottage & Palms,twi:660:0:1040:580:Crop B · Kettuvallam & Backwaters,gh:840:260:720:340:Crop C · Dugout Canoe & Laterite Bank,twi:1720:40:680:560:Crop D · Cheena Vala Fishing Nets",
        )

    @Test
    fun render170PinkCity() =
        renderNamed(
            "in/jaipur/pink_city",
            "biome_170_pink_city_v62_master_proof.png",
            "170 · India · Jaipur · Pink City (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Johari Bazaar Arcade & Awnings,twi:660:0:1040:580:Crop B · Hawa Mahal Honeycomb Facade,gh:840:260:720:340:Crop C · Auto-Rickshaw & Textile Cart,twi:1720:40:680:560:Crop D · East Chhatri & Bazaar Silks",
        )

    @Test
    fun render169Jaipur() =
        renderNamed(
            "in/jaipur",
            "biome_169_jaipur_v62_master_proof.png",
            "169 · India · Jaipur (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Colonnade Pavilion & Palms,twi:660:0:1040:580:Crop B · Amber Fort & Jal Mahal,gh:840:260:720:340:Crop C · Man Sagar Reflections & Lamps,twi:1720:40:680:560:Crop D · East Chhatris & Marigolds",
        )

    @Test
    fun render168Uluwatu() =
        renderNamed(
            "id/bali/uluwatu",
            "biome_168_uluwatu_v62_master_proof.png",
            "168 · Indonesia · Bali · Uluwatu (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Sheer Cliff & Pura Uluwatu,twi:660:0:1040:580:Crop B · Meru Towers & Sea Spray,gh:840:260:720:340:Crop C · Reef Barrels & Stone Lamps,twi:1720:40:680:560:Crop D · Bale Bengong & Frangipani",
        )

    @Test
    fun render167Canggu() =
        renderNamed(
            "id/bali/canggu",
            "biome_167_canggu_v62_master_proof.png",
            "167 · Indonesia · Bali · Canggu (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · West Bamboo Warung & Palms,twi:660:0:1040:580:Crop B · Tanah Lot & Echo Beach Surf,gh:840:260:720:340:Crop C · Black Sand Longboards & Beanbags,twi:1720:40:680:560:Crop D · East Warung & Surf Umbrellas",
        )

    @Test
    fun render166Bali() =
        renderNamed(
            "id/bali",
            "biome_166_bali_v62_master_proof.png",
            "166 · Indonesia · Bali (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Palms & Candi Bentar Gate,twi:660:0:1040:580:Crop B · Mount Agung & Ulun Danu Temple,gh:840:260:720:340:Crop C · Lake Bratan Lotus & Reflections,twi:1720:40:680:560:Crop D · East Penjor & Hibiscus",
        )

    @Test
    fun render165HongKong() =
        renderNamed(
            "hk/hong_kong",
            "biome_165_hong_kong_v62_master_proof.png",
            "165 · Hong Kong (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Tong Lau & Crimson Neon Sign,twi:660:0:1040:580:Crop B · Bank of China IFC2 & Peak,gh:840:260:720:340:Crop C · Star Ferry & Harbour Glints,twi:1720:40:680:560:Crop D · Red Junk Boat & Teal Neon",
        )

    @Test
    fun render164CampsBay() =
        renderNamed(
            "za/cape_town/camps_bay",
            "biome_164_camps_bay_v62_master_proof.png",
            "164 · South Africa · Cape Town · Camps Bay (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Coastal Pavilion & Palms,twi:660:0:1040:580:Crop B · Twelve Apostles & Sunset Surf,gh:840:260:720:340:Crop C · Tidal Pool Boulders & Umbrellas,twi:1720:40:680:560:Crop D · Coral Pavilion & Sand",
        )

    @Test
    fun render163BoKaap() =
        renderNamed(
            "za/cape_town/bo_kaap",
            "biome_163_bo_kaap_v62_master_proof.png",
            "163 · South Africa · Cape Town · Bo-Kaap (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Magenta & Turquoise Terraces,twi:660:0:1040:580:Crop B · Saffron Lime & Table Mountain,gh:840:260:720:340:Crop C · Stoep Steps Doors & Cobbles,twi:1720:40:680:560:Crop D · Violet & Emerald Houses",
        )

    @Test
    fun render162CapeTown() =
        renderNamed(
            "za/cape_town",
            "biome_162_cape_town_v62_master_proof.png",
            "162 · South Africa · Cape Town (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Harbor Warehouse & Devils Peak,twi:660:0:1040:580:Crop B · Table Mountain & Tablecloth Cloud,gh:840:240:720:360:Crop C · Clock Tower Cape Wheel & Yacht,twi:1720:40:680:560:Crop D · Lions Head & East Quay",
        )

    @Test
    fun render161Medina() =
        renderNamed(
            "ma/marrakech/medina",
            "biome_161_medina_v62_master_proof.png",
            "161 · Morocco · Marrakech · Medina (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Berber Rugs & Spice Cones,twi:660:0:1040:580:Crop B · Cedar Pergola & Lanterns,gh:840:240:720:360:Crop C · Zellij Fountain & Poufs,twi:1720:40:680:560:Crop D · East Souk Stall & Lamps",
        )

    @Test
    fun render160Gueliz() =
        renderNamed(
            "ma/marrakech/gueliz",
            "biome_160_gueliz_v62_master_proof.png",
            "160 · Morocco · Marrakech · Gueliz (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Art Deco Rose Facade & Citrus,twi:660:0:1040:580:Crop B · Majorelle Blue Villa & Bamboo,gh:840:260:720:340:Crop C · Water-Lily Basin & Yellow Urns,twi:1720:40:680:560:Crop D · East Cream Deco & Cacti",
        )

    @Test
    fun render159Marrakech() =
        renderNamed(
            "ma/marrakech",
            "biome_159_marrakech_v62_master_proof.png",
            "159 · Morocco · Marrakech (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Rose Riad & Orange Trees,twi:660:0:1040:580:Crop B · Koutoubia Minaret & High Atlas,gh:840:260:720:340:Crop C · Bab Agnaou & Caleche Carriage,twi:1720:40:680:560:Crop D · East Riad & Brass Lanterns",
        )

    @Test
    fun render158Nairobi() =
        renderNamed(
            "ke/nairobi_rift/nairobi",
            "biome_158_nairobi_v62_master_proof.png",
            "158 · Kenya · Nairobi (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Terracotta Corner & Jacaranda,twi:660:0:1040:580:Crop B · KICC Lotus Tower & Britam,gh:840:260:720:340:Crop C · Colorful Matatu Bus & Avenue,twi:1720:40:680:560:Crop D · East Cafe & Fallen Petals",
        )

    @Test
    fun render157RiftValley() =
        renderNamed(
            "ke/nairobi_rift",
            "biome_157_nairobi_rift_v62_master_proof.png",
            "157 · Kenya · Great Rift Valley (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:20:640:580:Crop A · Umbrella Acacia & Giraffe,twi:660:0:1040:580:Crop B · Mount Longonot & Savanna Sun,gh:840:260:720:340:Crop C · Soda Lake Flamingos & Trail,twi:1720:40:680:560:Crop D · East Acacia & Escarpment",
        )

    @Test
    fun render156WadiRum() =
        renderNamed(
            "jo/wadi_rum",
            "biome_156_wadi_rum_v62_master_proof.png",
            "156 · Jordan · Wadi Rum (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:20:640:580:Crop A · Seven Pillars Sandstone Massif,twi:660:0:1040:580:Crop B · Milky Way & Camel Caravan,gh:680:280:840:320:Crop C · Bedouin Tent Campfire & Dallah,twi:1720:40:680:560:Crop D · Um Fruth Natural Rock Arch",
        )

    @Test
    fun render155Jerusalem() =
        renderNamed(
            "il/jerusalem",
            "biome_155_jerusalem_v62_master_proof.png",
            "155 · Jerusalem (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Stone House & Cypresses,twi:660:0:1040:580:Crop B · Dome of the Rock & Iznik Tiles,gh:840:260:720:340:Crop C · Olive Trees & Old City Gates,twi:1720:40:680:560:Crop D · East Vaulted House & Lantern",
        )

    @Test
    fun render154Zamalek() =
        renderNamed(
            "eg/cairo/zamalek",
            "biome_154_zamalek_v62_master_proof.png",
            "154 · Egypt · Cairo · Zamalek (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Salmon Belle Epoque Villa & Palms,twi:660:0:1040:580:Crop B · Cairo Tower & Gezira Island,gh:840:260:720:340:Crop C · Houseboat & Poinciana Trees,twi:1720:40:680:560:Crop D · Cream Villa & Felucca Sail",
        )

    @Test
    fun render153IslamicCairo() =
        renderNamed(
            "eg/cairo/islamic_cairo",
            "biome_153_islamic_cairo_v62_master_proof.png",
            "153 · Egypt · Cairo · Historic Cairo (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Mashrabiya & Carpet Bazaar,twi:660:20:1040:560:Crop B · Bab Zuweila & Fanous Lanterns,gh:840:260:720:340:Crop C · Ablaq Portal & Amphorae,twi:1720:40:680:560:Crop D · East Townhouse & Qamariya",
        )

    @Test
    fun render152Cairo() =
        renderNamed(
            "eg/cairo",
            "biome_152_cairo_v62_master_proof.png",
            "152 · Egypt · Cairo (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Citadel Mosque & Palms,twi:660:20:1040:560:Crop B · Great Pyramids of Giza & Sphinx,gh:840:260:720:340:Crop C · Nile Feluccas & Reflections,twi:1720:40:680:560:Crop D · Zamalek Villa & Amphorae",
        )

    @Test
    fun render151Dubai() =
        renderNamed(
            "ae/dubai",
            "biome_151_dubai_v62_master_proof.png",
            "151 · UAE · Dubai (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Bastakiya Barjeel Wind-Tower,twi:660:0:1040:580:Crop B · Burj Khalifa & Burj Al Arab,gh:840:260:720:340:Crop C · Dubai Creek Abra & Palms,twi:1720:40:680:560:Crop D · East Bastakiya & Mashrabiya",
        )

    @Test
    fun render150Sultanahmet() =
        renderNamed(
            "tr/istanbul/sultanahmet",
            "biome_150_sultanahmet_v62_master_proof.png",
            "150 · Turkey · Istanbul · Sultanahmet (v6.2 · shard-04 · 150th Studio Scene!)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Hagia Sophia Dome & Buttresses,twi:660:40:1040:560:Crop B · Cypress Park & Konak Houses,gh:840:260:720:340:Crop C · Turquoise Fountain & Tulips,twi:1720:40:680:560:Crop D · Blue Mosque & Pencil Minarets",
        )

    @Test
    fun render149Karakoy() =
        renderNamed(
            "tr/istanbul/karakoy",
            "biome_149_karakoy_v62_master_proof.png",
            "149 · Turkey · Istanbul · Karakoy (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Karakoy Terminal & Lanterns,twi:660:40:1040:560:Crop B · Yeni Cami & Minarets,gh:840:260:720:340:Crop C · Galata Bridge Rods & Samovar,twi:1720:40:680:560:Crop D · Eminonu Wing & Bistro",
        )

    @Test
    fun render148Beyoglu() =
        renderNamed(
            "tr/istanbul/beyoglu",
            "biome_148_beyoglu_v62_master_proof.png",
            "148 · Turkey · Istanbul · Beyoglu (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Belle Epoque Passage & Lanterns,twi:660:40:1040:560:Crop B · Galata Tower & Pennants,gh:840:260:720:340:Crop C · Red Nostalji Tram & Rails,twi:1720:40:680:560:Crop D · East Passage & Cay Bistro",
        )

    @Test
    fun render147Istanbul() =
        renderNamed(
            "tr/istanbul",
            "biome_147_istanbul_v62_master_proof.png",
            "147 · Turkey · Istanbul (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Bazaar Townhouse & Lanterns,twi:660:40:1040:560:Crop B · Galata Tower & Ottoman Domes,gh:840:260:720:340:Crop C · Bosphorus Vapur Ferry & Quay,twi:1720:40:680:560:Crop D · Turkish Flag & East Bazaar",
        )

    @Test
    fun render146Stockholm() =
        renderNamed(
            "se/stockholm",
            "biome_146_stockholm_v62_master_proof.png",
            "146 · Sweden · Stockholm (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Stadshuset Three Crowns Spire,twi:660:40:1040:560:Crop B · Gamla Stan Gables & Riddarholmen,gh:840:260:720:340:Crop C · Djurgardsfarjan Ferry & Quay,twi:1720:40:680:560:Crop D · East Nordic Houses & Lamps",
        )

    @Test
    fun render145Belem() =
        renderNamed(
            "pt/lisbon/belem",
            "biome_145_belem_v62_master_proof.png",
            "145 · Portugal · Lisbon · Belem (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Pasteis de Belem & Palms,twi:660:40:1040:560:Crop B · Torre de Belem Fortress & Loggia,gh:980:260:640:340:Crop C · Sailboat & Padrao Monument,twi:1720:40:680:560:Crop D · East Palms & Ochre Kiosk",
        )

    @Test
    fun render144Baixa() =
        renderNamed(
            "pt/lisbon/baixa",
            "biome_144_baixa_v62_master_proof.png",
            "144 · Portugal · Lisbon · Baixa (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Pombaline Mansards & Carmo Arch,twi:660:40:1040:560:Crop B · Elevador de Santa Justa & Skywalk,gh:980:260:640:340:Crop C · Castanhas Cart & Calcada Waves,twi:1720:40:680:560:Crop D · Dusty Rose Facade & Planters",
        )

    @Test
    fun render143BairroAlto() =
        renderNamed(
            "pt/lisbon/bairro_alto",
            "biome_143_bairro_alto_v62_master_proof.png",
            "143 · Portugal · Lisbon · Bairro Alto (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Azulejo Facades & Bougainvillea,twi:660:40:1040:560:Crop B · Sao Joao Bunting & Tagus Vista,gh:840:260:720:340:Crop C · Elevador da Bica & Calcada,twi:1720:40:680:560:Crop D · Lavender Facade & Fado Tavern",
        )

    @Test
    fun render142Lisbon() =
        renderNamed(
            "pt/lisbon",
            "biome_142_lisbon_v62_master_proof.png",
            "142 · Portugal · Lisbon (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Pastel Rose Azulejo House,twi:660:40:1040:560:Crop B · Arco da Rua Augusta & Bridge,gh:840:260:720:340:Crop C · Cacilheiro Ferry & Calcada,twi:1720:40:680:560:Crop D · Cristo Rei & Ochre Facade",
        )

    @Test
    fun render141Flam() =
        renderNamed(
            "no/western_fjords/flam",
            "biome_141_flam_v62_master_proof.png",
            "141 · Norway · Western Fjords · Flam (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Flam Stasjon & Clock,twi:660:40:1040:560:Crop B · Flamsbana Train & Viaduct,gh:980:260:640:340:Crop C · Locomotive & Headlamp Beam,twi:1720:40:680:560:Crop D · Rowboat & Nordic Spruces",
        )

    @Test
    fun render140Bergen() =
        renderNamed(
            "no/western_fjords/bergen",
            "biome_140_bergen_v62_master_proof.png",
            "140 · Norway · Western Fjords · Bergen (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · End Wharf & Bryggen Gables,twi:660:40:1040:560:Crop B · Hanseatic Bryggen & Mt Floyen,gh:840:260:720:340:Crop C · Fishing Trawler & Fish Crates,twi:1720:40:680:560:Crop D · Floibanen Track & East Wharf",
        )

    @Test
    fun render139WesternFjords() =
        renderNamed(
            "no/western_fjords",
            "biome_139_western_fjords_v62_master_proof.png",
            "139 · Norway · Western Fjords (v6.2 · shard-04)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.82:24:60:false",
            "gh:0:40:640:560:Crop A · Crimson Rorbu & Buoy Pier,twi:660:40:1040:560:Crop B · Seven Sisters Falls & Aurora,gh:840:260:720:340:Crop C · Fjord Ferry & Hjell Rack,twi:1720:40:680:560:Crop D · Skagefla Cliff Farmstead & Shed",
        )

    @Test
    fun render138Jordaan() =
        renderNamed(
            "nl/amsterdam/jordaan",
            "biome_138_jordaan_v62_master_proof.png",
            "138 · Netherlands · Amsterdam · Jordaan (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Bruin Cafe & Festoon Lane,twi:660:40:1040:560:Crop B · Westerkerk Imperial Crown Spire,gh:840:280:660:320:Crop C · Tulip Bakfiets & Canal Edge,twi:1720:40:680:560:Crop D · Jordaan Bookshop & Gable Roofs",
        )

    @Test
    fun render137CanalRing() =
        renderNamed(
            "nl/amsterdam/canal_ring",
            "biome_137_canal_ring_v62_master_proof.png",
            "137 · Netherlands · Amsterdam · Canal Ring (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Patrician Mansions & Stoeps,twi:660:40:1040:560:Crop B · Magere Brug Lift-Beams & Elms,gh:720:260:720:340:Crop C · Woonboot Tulip Roof Garden,twi:1720:40:680:560:Crop D · Quay Lamps & Right Mansions",
        )

    @Test
    fun render136Amsterdam() =
        renderNamed(
            "nl/amsterdam",
            "biome_136_amsterdam_v62_master_proof.png",
            "136 · Netherlands · Amsterdam (v6.2 · shard-04)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Neck & Step Gable Houses,twi:660:40:1040:560:Crop B · Canal Row Reflections & Windmill,gh:840:260:720:340:Crop C · Brick Bridge Tulips & Bike,twi:1720:40:680:560:Crop D · Bell & Neck Merchant Houses",
        )

    @Test
    fun render135ValDorcia() =
        renderNamed(
            "it/tuscany/val_dorcia",
            "biome_135_val_dorcia_v62_master_proof.png",
            "135 · Italy · Tuscany · Val d'Orcia (v6.2 · shard-03 seal)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:680:560:Crop A · Stone Gatehouse & Vineyard Knoll,twi:700:40:1000:560:Crop B · Cappella di Vitaleta & Strada Bianca,gh:1060:240:720:360:Crop C · Trail Post & Lanterns,twi:1680:40:720:560:Crop D · Pienza Ridge Sheep & Wishing Well",
        )

    @Test
    fun render134Siena() =
        renderNamed(
            "it/tuscany/siena",
            "biome_134_siena_v62_master_proof.png",
            "134 · Italy · Tuscany · Siena (v6.2 · shard-03)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Ochre Palazzo & Contrada Banner,twi:660:40:1040:560:Crop B · Torre del Mangia & Palazzo Pubblico,gh:980:280:620:320:Crop C · Fonte Gaia & Shell Paving,twi:1720:40:680:560:Crop D · Duomo Dome Echo & Pennants",
        )

    @Test
    fun render133Florence() =
        renderNamed(
            "it/tuscany/florence",
            "biome_133_florence_v62_master_proof.png",
            "133 · Italy · Tuscany · Florence (v6.2 · shard-03)",
            "red_fox:0.15:24:62:true,alpaca:0.48:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Ochre Palazzo & Cafe Bistro,twi:660:40:1040:560:Crop B · Brunelleschi Duomo & Giotto,gh:840:260:720:340:Crop C · Ponte Vecchio Goldsmith Bays,twi:1720:40:680:560:Crop D · Lungarno Lamps & Rust Palazzo",
        )

    @Test
    fun render132Tuscany() =
        renderNamed(
            "it/tuscany",
            "biome_132_tuscany_v62_master_proof.png",
            "132 · Italy · Tuscany (v6.2 · shard-03)",
            "red_fox:0.16:24:62:true,alpaca:0.46:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Hilltop Towers & Stone Cantina,twi:660:40:1040:560:Crop B · Casale Colombaia & Chimney Smoke,gh:1060:240:720:360:Crop C · Wine Tasting Table & Barrels,twi:1720:40:680:560:Crop D · Pergola Vineyards & Olive Tree",
        )

    @Test
    fun render131Trastevere() =
        renderNamed(
            "it/rome/trastevere",
            "biome_131_trastevere_v62_master_proof.png",
            "131 · Italy · Rome · Trastevere (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Ivy Terracotta Palazzo,twi:660:40:1040:560:Crop B · Santa Maria Belltower & Mosaic,gh:840:260:720:340:Crop C · Fountain & Trattoria Lights,twi:1760:40:640:560:Crop D · Ochre Palazzo & Laundry",
        )

    @Test
    fun render130CentroStorico() =
        renderNamed(
            "it/rome/centro_storico",
            "biome_130_centro_storico_v62_master_proof.png",
            "130 · Italy · Rome · Centro Storico (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Blush Palazzo & Café,twi:660:40:1040:560:Crop B · Trevi Fountain & Pantheon Dome,gh:840:260:720:340:Crop C · Aquamarine Cascade & Basin,twi:1760:40:640:560:Crop D · Ochre Palazzo & Sampietrini",
        )

    @Test
    fun render129Rome() =
        renderNamed(
            "it/rome",
            "biome_129_rome_v62_master_proof.png",
            "129 · Italy · Rome (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Sienna Palazzo & Vespa,twi:660:40:1040:560:Crop B · Colosseum & Stone Pines,gh:840:200:720:380:Crop C · Travertine Arcades & Sampietrini,twi:1760:40:640:560:Crop D · Ochre Palazzo & Gelateria",
        )

    @Test
    fun render128Reykjavik() =
        renderNamed(
            "is/reykjavik",
            "biome_128_reykjavik_v62_master_proof.png",
            "128 · Iceland · Reykjavík (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Corrugated Blue & Mustard Houses,twi:660:0:1040:580:Crop B · Hallgrímskirkja & Aurora Borealis,gh:840:300:720:300:Crop C · Rainbow Street & Portal,twi:1760:40:640:560:Crop D · Crimson & Teal Nordic Houses",
        )

    @Test
    fun render127Dublin() =
        renderNamed(
            "ie/dublin",
            "biome_127_dublin_v62_master_proof.png",
            "127 · Ireland · Dublin (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Temple Bar Pub & Flower Boxes,twi:660:60:1040:540:Crop B · Ha'penny Bridge & Custom House,gh:920:260:640:340:Crop C · River Liffey Arch Reflections,twi:1760:40:640:560:Crop D · Colorful Georgian Doors & Fanlights",
        )

    @Test
    fun render126Oia() =
        renderNamed(
            "gr/cyclades/oia",
            "biome_126_oia_v62_master_proof.png",
            "126 · Greece · Cyclades · Oia (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Whitewash Villa & Bougainvillea,twi:660:40:980:560:Crop B · Three Blue Domes & Bell-Gable,gh:720:260:940:340:Crop C · Sunset Caldera & Amphorae,twi:1760:40:640:560:Crop D · Blush Cave Villa & Sconce",
        )

    @Test
    fun render125Cyclades() =
        renderNamed(
            "gr/cyclades",
            "biome_125_cyclades_v62_master_proof.png",
            "125 · Greece · Cyclades (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Whitewash & Bougainvillea,twi:660:40:980:560:Crop B · Cycladic Windmill & Chapel,gh:720:260:940:340:Crop C · Aegean Sailboat & Amphorae,twi:1760:40:640:560:Crop D · Cobalt Shutters & Sconce",
        )

    @Test
    fun render124Skye() =
        renderNamed(
            "gb/scottish_highlands/skye",
            "biome_124_skye_v62_master_proof.png",
            "124 · United Kingdom · Scottish Highlands · Isle of Skye (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:60:720:540:Crop A · Portree Blue & Rose Cottages,twi:740:60:740:540:Crop B · White Sage & Slate Row,gh:1380:0:560:520:Crop C · Old Man of Storr Needle,twi:1680:160:720:440:Crop D · Fishing Trawler & Lighthouse",
        )

    @Test
    fun render123ScottishHighlands() =
        renderNamed(
            "gb/scottish_highlands",
            "biome_123_scottish_highlands_v62_master_proof.png",
            "123 · United Kingdom · Scottish Highlands (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:640:480:Crop A · Whitewashed Bothy & Dyke,twi:680:40:1040:540:Crop B · Glenfinnan Viaduct & Steam Train,gh:840:280:660:320:Crop C · Loch Shiel Arches & Reflections,twi:1800:120:600:480:Crop D · Highland Cow & Scots Pines",
        )

    @Test
    fun render122Westminster() =
        renderNamed(
            "gb/london/westminster",
            "biome_122_westminster_v62_master_proof.png",
            "122 · United Kingdom · London · Westminster (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Whitehall Pub & Red Bus,twi:660:0:1040:580:Crop B · Nelson's Column & Gallery,gh:720:280:940:320:Crop C · Turquoise Trafalgar Fountains,twi:1760:40:640:560:Crop D · Whitehall Bookshop",
        )

    @Test
    fun render121Southwark() =
        renderNamed(
            "gb/london/southwark",
            "biome_121_southwark_v62_master_proof.png",
            "121 · United Kingdom · London · Southwark (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Warehouse & Artisan Bakery,twi:700:0:960:580:Crop B · The Shard Cathedral & Globe,gh:640:260:1100:340:Crop C · Borough Market Produce Stalls,twi:1760:40:640:560:Crop D · Hop Exchange & Cheese Shop",
        )

    @Test
    fun render120NottingHill() =
        renderNamed(
            "gb/london/kensington/notting_hill",
            "biome_120_notting_hill_v62_master_proof.png",
            "120 · United Kingdom · London · Kensington · Notting Hill (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Blush Pink & Duck-Egg Houses,twi:620:40:800:560:Crop B · Yellow Lavender & Mint Terrace,gh:620:260:720:340:Crop C · Portobello Antique Stalls,twi:1740:40:660:560:Crop D · Coral Bookshop & Florist",
        )

    @Test
    fun render119Kensington() =
        renderNamed(
            "gb/london/kensington",
            "biome_119_kensington_v62_master_proof.png",
            "119 · United Kingdom · London · Kensington (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · White Stucco & Patisserie,twi:660:0:1040:580:Crop B · Royal Albert Hall Dome & Frieze,gh:740:300:600:300:Crop C · Black London Cab & Railings,twi:1760:40:640:560:Crop D · Albertopolis & Bookshop",
        )

    @Test
    fun render118Shoreditch() =
        renderNamed(
            "gb/london/hackney/shoreditch",
            "biome_118_shoreditch_v62_master_proof.png",
            "118 · United Kingdom · London · Hackney · Shoreditch (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Warehouse Loft & Mural,twi:620:40:1140:560:Crop B · Overground Train & Truman Stack,gh:920:260:640:340:Crop C · Brick Lane Viaduct Arches,twi:1760:40:640:560:Crop D · Street Art Gallery & Neon",
        )

    @Test
    fun render117Hackney() =
        renderNamed(
            "gb/london/hackney",
            "biome_117_hackney_v62_master_proof.png",
            "117 · United Kingdom · London · Hackney (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Sourdough Bakery & Stock Brick,twi:720:20:960:580:Crop B · Art Deco Town Hall & Clock,gh:920:240:620:360:Crop C · Broadway Market Stalls & Bike,twi:1760:40:640:560:Crop D · Vinyl Florist & Flower Buckets",
        )

    @Test
    fun render116Greenwich() =
        renderNamed(
            "gb/london/greenwich",
            "biome_116_greenwich_v62_master_proof.png",
            "116 · United Kingdom · London · Greenwich (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Bookshop & Greenwich Tea Room,twi:620:20:940:580:Crop B · Observatory & Twin Naval Domes,gh:1480:100:460:500:Crop C · Cutty Sark Clipper & Masts,twi:1760:40:640:560:Crop D · Clockmaker & Prime Meridian",
        )

    @Test
    fun render115Camden() =
        renderNamed(
            "gb/london/camden",
            "biome_115_camden_v62_master_proof.png",
            "115 · United Kingdom · London · Camden (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Vinyl LP & Vintage Boot Shops,twi:620:80:1140:520:Crop B · Camden Lock Bridge & Viaduct,gh:920:280:660:320:Crop C · Regent's Canal Narrowboat,twi:1760:40:640:560:Crop D · Music Venue & Market Stalls",
        )

    @Test
    fun render114London() =
        renderNamed(
            "gb/london",
            "biome_114_london_v62_master_proof.png",
            "114 · United Kingdom · London (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Victorian Pub & K6 Phone Box,twi:620:0:980:580:Crop B · Big Ben & Parliament,gh:920:260:720:340:Crop C · Westminster Bridge Bus & Eye,twi:1760:40:640:560:Crop D · Bookshop & Royal Mail Box",
        )

    @Test
    fun render113Bibury() =
        renderNamed(
            "gb/cotswolds/bibury",
            "biome_113_bibury_v62_master_proof.png",
            "113 · United Kingdom · The Cotswolds · Bibury (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Swan Inn & Tea Room,twi:660:40:1080:560:Crop B · Arlington Row Gables,gh:980:200:560:400:Crop C · River Coln Bridge & Swans,twi:1780:60:620:540:Crop D · Cottage Row & Oaks",
        )

    @Test
    fun render112Cotswolds() =
        renderNamed(
            "gb/cotswolds",
            "biome_112_cotswolds_v62_master_proof.png",
            "112 · United Kingdom · The Cotswolds (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Tea Room & Red Postbox,twi:780:20:820:580:Crop B · Cotswold Manor & Spire,gh:1380:160:520:440:Crop C · Sheep Pasture & Dry-Stone Wall,twi:1780:60:620:540:Crop D · Rose Cottage & Oaks",
        )

    @Test
    fun render111Gordes() =
        renderNamed(
            "fr/provence/gordes",
            "biome_111_gordes_v62_master_proof.png",
            "111 · France · Provence · Gordes (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Olive-Oil Atelier & Cypress,twi:740:0:920:580:Crop B · Gordes Cliff & Château Summit,gh:1380:140:520:460:Crop C · Tiered Stone Houses & Calade,twi:1780:60:620:540:Crop D · Savonnerie Café & Olive Tree",
        )

    @Test
    fun render110Provence() =
        renderNamed(
            "fr/provence",
            "biome_110_provence_v62_master_proof.png",
            "110 · France · Provence (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:60:660:540:Crop A · Dry-Stone Borie & Lavender Baskets,twi:780:40:840:560:Crop B · Mas Provençal & Cypresses,gh:1380:180:520:420:Crop C · Purple Lavender Rows & Lane,twi:1780:60:620:540:Crop D · Savonnerie Atelier & Olive Tree",
        )

    @Test
    fun render109SaintGermain() =
        renderNamed(
            "fr/paris/saint_germain",
            "biome_109_saint_germain_v62_master_proof.png",
            "109 · France · Paris · Saint-Germain (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:20:640:580:Crop A · Emerald Literary Café,twi:820:0:760:580:Crop B · Romanesque Abbey & Spire,gh:1380:60:460:520:Crop C · Boulevard Row & Bistros,twi:1780:40:620:560:Crop D · Burgundy Bookshop Café",
        )

    @Test
    fun render108Abbesses() =
        renderNamed(
            "fr/paris/montmartre/abbesses",
            "biome_108_abbesses_v62_master_proof.png",
            "108 · France · Paris · Montmartre · Abbesses (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:20:640:580:Crop A · Boulangerie & Mansard,twi:820:0:760:580:Crop B · Guimard Métro & St-Jean,gh:1380:140:460:460:Crop C · Striped Carousel & Park,twi:1780:40:620:560:Crop D · Fleuriste & Flower Buckets",
        )

    @Test
    fun render107Montmartre() =
        renderNamed(
            "fr/paris/montmartre",
            "biome_107_montmartre_v62_master_proof.png",
            "107 · France · Paris · Montmartre (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:20:640:580:Crop A · La Maison Rose Café,twi:800:0:820:580:Crop B · Sacré-Cœur Domes & Stairs,gh:1380:140:460:460:Crop C · Artist Easel & Moulin,twi:1780:40:620:560:Crop D · Montmartre Atelier & Lampadaires",
        )

    @Test
    fun render106LeMarais() =
        renderNamed(
            "fr/paris/le_marais",
            "biome_106_le_marais_v62_master_proof.png",
            "106 · France · Paris · Le Marais (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:20:640:580:Crop A · Red-Brick Boulangerie Arcade,twi:820:0:760:580:Crop B · Pavillon du Roi & Fountain,gh:1380:60:460:520:Crop C · Quoining & Parterre Hedge,twi:1780:40:620:560:Crop D · Marais Art Gallery & Mansard",
        )

    @Test
    fun render105LatinQuarter() =
        renderNamed(
            "fr/paris/latin_quarter",
            "biome_105_latin_quarter_v62_master_proof.png",
            "105 · France · Paris · Latin Quarter (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:20:640:580:Crop A · Green Bookshop & Crates,twi:820:0:760:580:Crop B · Panthéon Dome & Colonnade,gh:1380:60:460:520:Crop C · Sorbonne Row & Lampadaires,twi:1780:40:620:560:Crop D · Corner Café & Terrace",
        )

    @Test
    fun render104CanalSaintMartin() =
        renderNamed(
            "fr/paris/canal_saint_martin",
            "biome_104_canal_saint_martin_v62_master_proof.png",
            "104 · France · Paris · Canal Saint-Martin (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:20:640:580:Crop A · 10e Bistrot & Terrace,twi:660:40:1080:560:Crop B · Mint Footbridge & Péniche,gh:1380:180:460:420:Crop C · Canal Lock & Reflections,twi:1780:40:620:560:Crop D · Librairie & Chestnut Trees",
        )

    @Test
    fun render103Paris() =
        renderNamed(
            "fr/paris",
            "biome_103_paris_v62_master_proof.png",
            "103 · France · Paris (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:20:640:580:Crop A · Haussmann Mansard & Boulangerie,twi:840:0:720:580:Crop B · Eiffel Tower & Rotating Beacon,gh:720:140:520:460:Crop C · Seine Bridge & Bouquinistes,twi:1780:40:620:560:Crop D · Left Bank Librairie & Lampadaires",
        )

    @Test
    fun render102Gracia() =
        renderNamed(
            "es/barcelona/gracia",
            "biome_102_gracia_v62_master_proof.png",
            "102 · Spain · Barcelona · Gràcia (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Vermutería & Balconies,twi:840:0:720:580:Crop B · Torre del Rellotge & Bell,gh:1380:60:460:520:Crop C · Festes Garlands & Parasol,twi:1780:50:620:550:Crop D · Sage Llibreria & Ceramics",
        )

    @Test
    fun render101Gothic() =
        renderNamed(
            "es/barcelona/gothic",
            "biome_101_gothic_v62_master_proof.png",
            "101 · Spain · Barcelona · Gothic Quarter (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:20:680:560:Crop A · Medieval Bakery & Balconies,twi:660:0:980:580:Crop B · Pont del Bisbe & Cathedral,gh:980:20:460:520:Crop C · Cathedral Lantern Spire,twi:1720:40:680:560:Crop D · Artisan Bookshop & Lanterns",
        )

    @Test
    fun render100Eixample() =
        renderNamed(
            "es/barcelona/eixample",
            "biome_100_eixample_v62_master_proof.png",
            "100 · Spain · Barcelona · Eixample (v6.2 · shard-03 · 100th Studio Scene!)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:20:640:580:Crop A · Casa Amatller & Café,twi:840:0:720:580:Crop B · Casa Batlló Dragon Roof,gh:1380:60:460:520:Crop C · Banc-Fanal & Plane Tree,twi:1780:50:620:550:Crop D · Chamfered Xamfrà Block",
        )

    @Test
    fun render099Barcelona() =
        renderNamed(
            "es/barcelona",
            "biome_099_barcelona_v62_master_proof.png",
            "099 · Spain · Barcelona (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Modernisme Bakery & Palms,twi:780:0:840:580:Crop B · Sagrada Família Spires,gh:1380:60:460:520:Crop C · Cranes & Mediterranean Sea,twi:1780:50:620:550:Crop D · Vermutería & Panot Tiles",
        )

    @Test
    fun render098Copenhagen() =
        renderNamed(
            "dk/copenhagen",
            "biome_098_copenhagen_v62_master_proof.png",
            "098 · Denmark · Copenhagen (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:80:680:520:Crop A · Nyhavn Gables & Sailboat,twi:760:20:720:560:Crop B · Vor Frelsers & Christiansborg,gh:1320:80:580:520:Crop C · Børsen Spire & Wooden Ship,twi:1740:100:660:520:Crop D · Harbor Quay & Café Terrace",
        )

    @Test
    fun render097PrenzlauerBerg() =
        renderNamed(
            "de/berlin/prenzlauer_berg",
            "biome_097_prenzlauer_berg_v62_master_proof.png",
            "097 · Germany · Berlin · Prenzlauer Berg (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Pastel Altbau & Eisdiele,twi:780:20:820:570:Crop B · Wasserturm & Park Mound,gh:1380:60:460:520:Crop C · Kollwitzkiez Rowhouses,twi:1780:50:620:550:Crop D · Mint Bookshop & Weinbar",
        )

    @Test
    fun render096Mitte() =
        renderNamed(
            "de/berlin/mitte",
            "biome_096_mitte_v62_master_proof.png",
            "096 · Germany · Berlin · Mitte (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Hackesche Höfe Café,twi:780:10:840:580:Crop B · Berliner Dom & Copper Dome,gh:1380:60:460:520:Crop C · Museum Island Colonnade,twi:1780:50:620:550:Crop D · Auguststraße Bauhaus Gallery",
        )

    @Test
    fun render095Kreuzberg() =
        renderNamed(
            "de/berlin/kreuzberg",
            "biome_095_kreuzberg_v62_master_proof.png",
            "095 · Germany · Berlin · Kreuzberg (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Oranienstraße Späti & Mural,twi:780:20:720:570:Crop B · Oberbaumbrücke & U1 Train,gh:1380:20:460:560:Crop C · Twin Neo-Gothic Turrets,twi:1780:50:620:550:Crop D · Brick Turkish Bakery",
        )

    @Test
    fun render094Berlin() =
        renderNamed(
            "de/berlin",
            "biome_094_berlin_v62_master_proof.png",
            "094 · Germany · Berlin (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Berlin Altbau & Bäckerei,twi:780:40:680:550:Crop B · Brandenburg Gate & U-Bahn,gh:1380:20:480:570:Crop C · Fernsehturm TV Tower,twi:1780:50:620:550:Crop D · Brick Gallery & Vinyl Shop",
        )

    @Test
    fun render093Prague() =
        renderNamed(
            "cz/prague",
            "biome_093_prague_v62_master_proof.png",
            "093 · Czechia · Prague (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Malá Strana & Marionettes,twi:680:20:840:570:Crop B · Prague Castle & Charles Bridge,gh:1380:40:460:540:Crop C · Bridge Tower & Vltava,twi:1780:50:620:550:Crop D · Orloj Clock & Trdelník",
        )

    @Test
    fun render092Interlaken() =
        renderNamed(
            "ch/bernese_oberland/interlaken",
            "biome_092_interlaken_v62_master_proof.png",
            "092 · Switzerland · Bernese Oberland · Interlaken (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Höheweg Confiserie & Watches,twi:700:20:820:570:Crop B · Paragliders & Grand Hotel,gh:1380:40:440:520:Crop C · Jungfrau & Aare Canal,twi:1780:50:620:550:Crop D · Bootsverleih & Swiss Flag",
        )

    @Test
    fun render091Grindelwald() =
        renderNamed(
            "ch/bernese_oberland/grindelwald",
            "biome_091_grindelwald_v62_master_proof.png",
            "091 · Switzerland · Bernese Oberland · Grindelwald (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Ski Chalet & Wooden Skis,twi:660:30:860:560:Crop B · Eiger Nordwand & Gondola,gh:1340:90:480:510:Crop C · Alpine Chapel & Meadows,twi:1780:60:620:540:Crop D · Bäckerei & Bretzels",
        )

    @Test
    fun render090BerneseOberland() =
        renderNamed(
            "ch/bernese_oberland",
            "biome_090_bernese_oberland_v62_master_proof.png",
            "090 · Switzerland · Bernese Oberland (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Swiss Gasthof & Geraniums,twi:660:30:860:560:Crop B · Eiger Mönch & Jungfrau,gh:1220:100:540:490:Crop C · Alpine Viaduct & Red Train,twi:1780:60:620:540:Crop D · Käserei Cheese Shop",
        )

    @Test
    fun render089Vienna() =
        renderNamed(
            "at/vienna",
            "biome_089_vienna_v62_master_proof.png",
            "089 · Austria · Vienna (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Grand Kaffeehaus & Sachertorte,twi:780:20:640:570:Crop B · Stephansdom & Zigzag Roof,gh:1380:60:480:530:Crop C · Wiener Riesenrad Wheel,twi:1780:50:620:550:Crop D · Ringstraße Music House",
        )

    @Test
    fun render088Ollantaytambo() =
        renderNamed(
            "pe/sacred_valley/ollantaytambo",
            "biome_088_ollantaytambo_v62_master_proof.png",
            "088 · Peru · Sacred Valley · Ollantaytambo (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:60:640:540:Crop A · Inca Cancha & Ichu Roof,twi:620:30:860:550:Crop B · Temple Hill & Six Monoliths,gh:1440:40:460:540:Crop C · Pinkuylluna Qollqas,twi:1780:50:620:550:Crop D · Panadería & Acequia Canal",
        )

    @Test
    fun render087Cusco() =
        renderNamed(
            "pe/sacred_valley/cusco",
            "biome_087_cusco_v62_master_proof.png",
            "087 · Peru · Sacred Valley · Cusco (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:60:640:540:Crop A · Hatunrumiyoc & Balcón Cusqueño,twi:740:40:920:550:Crop B · Catedral del Cusco & Belfries,gh:1380:60:520:540:Crop C · Baroque Towers & Rooftops,twi:1760:70:640:530:Crop D · Plaza de Armas Portales",
        )

    @Test
    fun render086SacredValley() =
        renderNamed(
            "pe/sacred_valley",
            "biome_086_sacred_valley_v62_master_proof.png",
            "086 · Peru · Sacred Valley (v6.2 · shard-03)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:60:640:540:Crop A · Weaving House & Aguayos,twi:680:40:760:550:Crop B · Cordillera & Inca Andenes,gh:1380:80:480:520:Crop C · Eucalyptus & River,twi:1800:70:600:530:Crop D · Inca-Ashlar Chichería",
        )

    @Test
    fun render085Medellin() =
        renderNamed(
            "co/medellin",
            "biome_085_medellin_v62_master_proof.png",
            "085 · Colombia · Medellín (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:60:640:540:Crop A · Comuna 13 Terrace & Flowers,twi:680:40:720:540:Crop B · Metrocable & Aburrá Valley,gh:1340:50:520:540:Crop C · Santo Domingo Station & Cabins,twi:1800:70:600:530:Crop D · Panadería & Guayacán Plaza",
        )

    @Test
    fun render084Patagonia() =
        renderNamed(
            "cl/patagonia",
            "biome_084_patagonia_v62_master_proof.png",
            "084 · Chile · Patagonia (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:40:640:560:Crop A · Estancia Refugio & Chimney,twi:680:40:740:560:Crop B · Torres del Paine & Lago Pehoé,gh:1380:110:480:490:Crop C · Lenga Tree & Pier,twi:1800:50:600:550:Crop D · A-Frame Mirador & Mate Café",
        )

    @Test
    fun render083SantaTeresa() =
        renderNamed(
            "br/rio/santa_teresa",
            "biome_083_santa_teresa_v62_master_proof.png",
            "083 · Brazil · Rio de Janeiro · Santa Teresa (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:60:640:540:Crop A · Casarão & Bougainvillea,twi:620:60:680:530:Crop B · Arcos da Lapa & Bondinho,gh:1280:60:580:530:Crop C · Aqueduct Arches & Valley,twi:1800:80:600:520:Crop D · Coral Boteco & Azulejos",
        )

    @Test
    fun render082Ipanema() =
        renderNamed(
            "br/rio/ipanema",
            "biome_082_ipanema_v62_master_proof.png",
            "082 · Brazil · Rio de Janeiro · Ipanema (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:80:640:520:Crop A · Modernista Terrace & Café,twi:680:50:680:540:Crop B · Morro Dois Irmãos & Surf,gh:1320:110:560:490:Crop C · Posto 9 Tower & Umbrellas,twi:1840:90:560:520:Crop D · Seaside Quiosque & Palms",
        )

    @Test
    fun render081Rio() =
        renderNamed(
            "br/rio",
            "biome_081_rio_v62_master_proof.png",
            "081 · Brazil · Rio de Janeiro (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:110:640:500:Crop A · Selarón Steps & Villa,twi:660:60:520:500:Crop B · Sugarloaf & Bondinho,gh:1140:40:460:520:Crop C · Corcovado & Cristo,twi:1680:110:720:500:Crop D · Yellow Tram & Suco Bar",
        )

    @Test
    fun render080SanTelmo() =
        renderNamed(
            "ar/buenos_aires/san_telmo",
            "biome_080_san_telmo_v62_master_proof.png",
            "080 · Argentina · Buenos Aires · San Telmo (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:90:840:510:Crop A · Colonial Mansion & Antiques,twi:920:60:560:520:Crop B · Mercado de San Telmo,gh:1560:110:440:500:Crop C · Tango Milonga Café,twi:1980:110:420:500:Crop D · Cobalt Antique Bookshop",
        )

    @Test
    fun render079Palermo() =
        renderNamed(
            "ar/buenos_aires/palermo",
            "biome_079_palermo_v62_master_proof.png",
            "079 · Argentina · Buenos Aires · Palermo (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:110:480:500:Crop A · Palermo Soho Mural,twi:460:110:360:500:Crop B · Design Boutique,gh:840:80:740:520:Crop C · El Rosedal Rose Pergola,twi:1580:110:820:500:Crop D · Parrilla Café & Vinyl Shop",
        )

    @Test
    fun render078BuenosAires() =
        renderNamed(
            "ar/buenos_aires",
            "biome_078_buenos_aires_v62_master_proof.png",
            "078 · Argentina · Buenos Aires (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:60:840:540:Crop A · Belle Époque & Café Porteño,twi:920:20:560:540:Crop B · Obelisco & Jacarandas,gh:1540:80:460:520:Crop C · Teatro Colón & Taxi,twi:1980:110:420:500:Crop D · Librería Porteña",
        )

    @Test
    fun render077Woodstock() =
        renderNamed(
            "us/vermont/woodstock",
            "biome_077_woodstock_v62_master_proof.png",
            "077 · United States · Vermont · Woodstock (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:60:520:540:Crop A · Woodstock Brick Inn,twi:500:130:260:470:Crop B · Village Green Gazebo,gh:840:80:740:520:Crop C · Middle Covered Bridge & River,twi:1660:110:740:500:Crop D · General Store & Bookshop",
        )

    @Test
    fun render076Vermont() =
        renderNamed(
            "us/vermont",
            "biome_076_vermont_v62_master_proof.png",
            "076 · United States · Vermont (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:60:700:540:Crop A · Red Barn & Fieldstone Silo,twi:680:130:560:470:Crop B · Pasture Hay Bales & Cow,gh:1560:60:440:540:Crop C · White Village Schoolhouse,twi:1960:110:440:500:Crop D · Cider Mill & Apple Crates",
        )

    @Test
    fun render075Sunset() =
        renderNamed(
            "us/sf/sunset",
            "biome_075_sunset_v62_master_proof.png",
            "075 · United States · California · SF · Outer Sunset (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:110:500:500:Crop A · Pastel Doelger Homes,twi:480:140:380:460:Crop B · Surf Shack & Boards,gh:840:80:720:500:Crop C · Ocean Beach & Murphy Windmill,twi:1580:120:820:490:Crop D · N-Judah & Corner Bakery",
        )

    @Test
    fun render074NorthBeach() =
        renderNamed(
            "us/sf/north_beach",
            "biome_074_north_beach_v62_master_proof.png",
            "074 · United States · California · SF · North Beach (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:90:800:510:Crop A · Bookshop & Italian Caffè,twi:860:60:340:500:Crop B · Coit Tower & Telegraph Hill,gh:1160:20:420:540:Crop C · Sts Peter & Paul Church,twi:1580:110:820:500:Crop D · Trattoria & Pasticceria",
        )

    @Test
    fun render073Valencia() =
        renderNamed(
            "us/sf/mission/valencia",
            "biome_073_valencia_v62_master_proof.png",
            "073 · United States · California · SF · Mission · Valencia Street (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:110:480:500:Crop A · Coffee Roaster,twi:450:110:460:500:Crop B · Indie Bookshop & Zines,gh:920:40:560:520:Crop C · Sutro Tower & Twin Peaks,twi:1480:110:920:500:Crop D · Bike Shop & Parklet",
        )

    @Test
    fun render072Mission() =
        renderNamed(
            "us/sf/mission",
            "biome_072_mission_v62_master_proof.png",
            "072 · United States · California · SF · Mission District (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:110:500:500:Crop A · Clarion Mural Wall,twi:480:110:420:500:Crop B · Panadería & Papel Picado,gh:880:40:640:540:Crop C · Mission Dolores & Palms,twi:1480:110:920:500:Crop D · Taquería & Bookshop",
        )

    @Test
    fun render071Marina() =
        renderNamed(
            "us/sf/marina",
            "biome_071_marina_v62_master_proof.png",
            "071 · United States · California · SF · Marina (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:110:420:490:Crop A · Yacht Club Boathouse,twi:360:110:640:460:Crop B · Golden Gate & Sailboats,gh:1060:60:680:520:Crop C · Palace of Fine Arts,twi:1800:100:600:500:Crop D · Mission Revival Rowhouses",
        )

    @Test
    fun render070HayesValley() =
        renderNamed(
            "us/sf/hayes_valley",
            "biome_070_hayes_valley_v62_master_proof.png",
            "070 · United States · California · SF · Hayes Valley (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:90:820:510:Crop A · Edwardian & Design Gallery,twi:920:20:560:520:Crop B · SF City Hall Dome,gh:1480:110:500:500:Crop C · Container Biergarten,twi:1920:110:480:500:Crop D · Book & Flower Shop",
        )

    @Test
    fun render069Haight() =
        renderNamed(
            "us/sf/haight",
            "biome_069_haight_v62_master_proof.png",
            "069 · United States · California · SF · Haight-Ashbury (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:80:660:520:Crop A · Queen Anne Turret & Records,twi:920:60:560:500:Crop B · Conservatory of Flowers,gh:1480:110:640:500:Crop C · Sunburst Mural & Camper Van,twi:1960:120:440:500:Crop D · Book & Tea House",
        )

    @Test
    fun render068Sf() =
        renderNamed(
            "us/sf",
            "biome_068_sf_v62_master_proof.png",
            "068 · United States · California · San Francisco (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:180:60:680:460:Crop A · Golden Gate & Karl Fog,twi:1100:60:640:440:Crop B · Alcatraz · Transamerica · SF,gh:1140:300:640:340:Crop C · Crimson Cable Car & Rails,twi:1720:90:680:520:Crop D · Alamo Sq. Painted Ladies",
        )

    @Test
    fun render067CapitolHill() =
        renderNamed(
            "us/seattle/capitol_hill",
            "biome_067_capitol_hill_v62_master_proof.png",
            "067 · United States · Washington · Seattle · Capitol Hill (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,corgi:0.49:24:60:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:690:500:Crop A · Pike/Pine & Vinyl Bar,twi:740:60:460:520:Crop B · Water Tower & Dome,gh:1040:100:600:480:Crop C · Conservatory Palms & Pool,twi:1680:110:720:510:Crop D · Arts Cafe & Bakery",
        )

    @Test
    fun render066Ballard() =
        renderNamed(
            "us/seattle/ballard",
            "biome_066_ballard_v62_master_proof.png",
            "066 · United States · Washington · Seattle · Ballard (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:670:500:Crop A · Nordic Bakery & Chandlery,twi:660:80:460:480:Crop B · Ballard Locks & Spillway,gh:1040:100:640:480:Crop C · Trawler & Nordic Flags,twi:1680:110:720:510:Crop D · Brewery & Scandi Gable",
        )

    @Test
    fun render065Seattle() =
        renderNamed(
            "us/seattle",
            "biome_065_seattle_v62_master_proof.png",
            "065 · United States · Washington · Seattle (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:640:500:Crop A · Pike Place & Space Needle,twi:660:40:640:500:Crop B · Columbia · Smith · Rainier,gh:1180:140:520:420:Crop C · Washington State Ferry,twi:1620:80:780:520:Crop D · Great Wheel & Pier Shed",
        )

    @Test
    fun render064SantaFe() =
        renderNamed(
            "us/santa_fe",
            "biome_064_santa_fe_v62_master_proof.png",
            "064 · United States · New Mexico · Santa Fe (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:700:500:Crop A · Gallery & Ristras,twi:680:60:520:520:Crop B · Adobe Chapel & Belfry,gh:1160:110:500:480:Crop C · Sangre de Cristo & Cactus,twi:1620:110:780:520:Crop D · Turquoise Cafe & Casita",
        )

    @Test
    fun render063Hawthorne() =
        renderNamed(
            "us/portland/hawthorne",
            "biome_063_hawthorne_v62_master_proof.png",
            "063 · United States · Oregon · Portland · Hawthorne (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,corgi:0.49:24:60:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:720:500:Crop A · Craftsman & Vinyl Shop,twi:730:60:580:520:Crop B · Art Deco Marquee & Dome,gh:1260:110:560:500:Crop C · Tea Nook & Slate Bungalow,twi:1740:120:660:500:Crop D · Espresso Bar & A-Frame",
        )

    @Test
    fun render062Portland() =
        renderNamed(
            "us/portland",
            "biome_062_portland_v62_master_proof.png",
            "062 · United States · Oregon · Portland (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:630:500:Crop A · Roastery & Bookshop,twi:580:40:640:500:Crop B · Mount Hood & Kayak,gh:1160:110:640:460:Crop C · St. Johns Cathedral Bridge,twi:1740:110:660:520:Crop D · Food-Cart Pod & Taproom",
        )

    @Test
    fun render061StGeorge() =
        renderNamed(
            "us/nyc/staten_island/st_george",
            "biome_061_st_george_v62_master_proof.png",
            "061 · United States · NYC · Staten Island · St. George (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,corgi:0.49:24:60:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:740:500:Crop A · Terminal & Clocktower,twi:740:120:520:460:Crop B · Docked Ferry Slip,gh:1180:60:560:520:Crop C · Borough Hall & Cupola,twi:1680:60:720:520:Crop D · Victorian Hills & Porches",
        )

    @Test
    fun render060StatenIsland() =
        renderNamed(
            "us/nyc/staten_island",
            "biome_060_staten_island_v62_master_proof.png",
            "060 · United States · NYC · Staten Island (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:460:460:Crop A · Lighthouse & Liberty,twi:680:40:640:500:Crop B · One WTC & SI Ferry,gh:1360:110:640:440:Crop C · Verrazzano-Narrows,twi:1180:380:720:340:Crop D · Telescope & Esplanade",
        )

    @Test
    fun render059Lic() =
        renderNamed(
            "us/nyc/queens/lic",
            "biome_059_lic_v62_master_proof.png",
            "059 · United States · NYC · Queens · Long Island City (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:160:110:500:480:Crop A · Gantry Transfer Bridges,twi:620:20:640:500:Crop B · UN · Chrysler · Citicorp,gh:1320:140:580:460:Crop C · Queensboro & NYC Ferry,twi:1760:80:640:520:Crop D · Retro Neon & Brick Loft",
        )

    @Test
    fun render058Flushing() =
        renderNamed(
            "us/nyc/queens/flushing",
            "biome_058_flushing_v62_master_proof.png",
            "058 · United States · NYC · Queens · Flushing (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,corgi:0.50:24:60:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:670:500:Crop A · Dim-Sum & Apothecary,twi:650:50:660:530:Crop B · Flushing Town Hall & Clock,gh:1160:110:580:460:Crop C · Paifang Arch & 7-Train,twi:1680:110:720:520:Crop D · Boba & Lantern Market",
        )

    @Test
    fun render057Astoria() =
        renderNamed(
            "us/nyc/queens/astoria",
            "biome_057_astoria_v62_master_proof.png",
            "057 · United States · NYC · Queens · Astoria (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:640:500:Crop A · Taverna & Byzantine Dome,twi:610:80:900:520:Crop B · Hell Gate Arch & Tugboat,gh:1560:80:660:520:Crop C · Right Tower & Brick Row,twi:1920:140:480:500:Crop D · Bakery & Bistro Glow",
        )

    @Test
    fun render056Queens() =
        renderNamed(
            "us/nyc/queens",
            "biome_056_queens_v62_master_proof.png",
            "056 · United States · NYC · Queens (v6.2 · shard-02)",
            "red_fox:0.20:24:62:true,alpaca:0.49:24:64:true,tuxedo_cat:0.81:24:60:false",
            "gh:300:60:520:460:Crop A · NY State Pavilion & Towers,twi:860:40:680:520:Crop B · The Unisphere & Mist,gh:1560:120:760:420:Crop C · 7-Train & LIC Skyline,twi:620:360:1140:340:Crop D · Reflecting Pool & Lamps",
        )

    @Test
    fun render055WestVillage() =
        renderNamed(
            "us/nyc/manhattan/west_village",
            "biome_055_west_village_v62_master_proof.png",
            "055 · United States · NYC · Manhattan · West Village (v6.2 · shard-02)",
            "red_fox:0.19:24:62:true,shiba_inu:0.50:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:640:500:Crop A · Bakery & Bistro,twi:640:80:780:520:Crop B · Jazz Cellar & Ivy,gh:1700:120:700:500:Crop C · Village Bookshop & Bike,twi:620:420:1140:360:Crop D · Cobblestones & Glow",
        )

    @Test
    fun render054UpperWest() =
        renderNamed(
            "us/nyc/manhattan/upper_west",
            "biome_054_upper_west_v62_master_proof.png",
            "054 · United States · NYC · Manhattan · Upper West Side (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,corgi:0.49:24:60:true,tuxedo_cat:0.84:24:60:false",
            "gh:260:40:640:500:Crop A · San Remo & Deli,twi:720:20:960:540:Crop B · The Dakota Gables,gh:1740:100:660:520:Crop C · Bookshop & Autumn Elm,twi:620:360:1140:360:Crop D · Courtyard Gate & Bench",
        )

    @Test
    fun render053Soho() =
        renderNamed(
            "us/nyc/manhattan/soho",
            "biome_053_soho_v62_master_proof.png",
            "053 · United States · NYC · Manhattan · SoHo (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,alpaca:0.48:24:64:true,tuxedo_cat:0.82:24:60:false",
            "gh:0:80:720:540:Crop A · Greene St. & Patisserie,twi:780:40:840:540:Crop B · Cast-Iron Art Gallery,gh:1640:60:740:520:Crop C · Mercer St. & Boutique,twi:620:420:1140:360:Crop D · Vault Lights & Cobbles",
        )

    @Test
    fun render052Harlem() =
        renderNamed(
            "us/nyc/manhattan/harlem",
            "biome_052_harlem_v62_master_proof.png",
            "052 · United States · NYC · Manhattan · Harlem (v6.2 · shard-02)",
            "red_fox:0.18:24:62:true,shiba_inu:0.49:24:64:true,tuxedo_cat:0.84:24:60:false",
            "gh:0:120:640:500:Crop A · Brownstones & Jazz,twi:740:20:880:520:Crop B · Apollo Blade & Marquee,gh:1680:100:720:520:Crop C · Bakery & Bookshop,twi:620:360:1100:360:Crop D · Subway & Reflections",
        )

    @Test
    fun render051Chinatown() {
        renderNamed(
            id = "us/nyc/manhattan/chinatown",
            outName = "biome_051_chinatown_v62_master_proof.png",
            title = "051 · United States · NYC · Manhattan · Chinatown (v6.2 · shard-02)",
            friendsSpec =
                "red_fox:0.18:24:62:true,shiba_inu:0.50:24:64:true,tuxedo_cat:0.84:24:60:false",
            cropsSpec =
                "gh:0:120:620:500:Crop A · Dim Sum & Phone Booth,twi:740:40:920:520:Crop B · Pagoda Eaves & Lanterns,gh:1560:120:840:500:Crop C · Bakery & Market Crates,twi:620:360:1160:360:Crop D · Lantern Reflections",
        )
    }

    @Test
    fun render050Manhattan() {
        renderNamed(
            id = "us/nyc/manhattan",
            outName = "biome_050_manhattan_v62_master_proof.png",
            title = "050 · United States · NYC · Manhattan (v6.2 · shard-02)",
            friendsSpec =
                "red_fox:0.21:24:62:true,alpaca:0.48:24:64:true,tuxedo_cat:0.80:24:60:false",
            cropsSpec =
                "gh:660:10:680:520:Crop A · Billionaires' Row & Bow Bridge,twi:1440:40:620:520:Crop B · The Plaza & Empire State,gh:340:340:580:300:Crop C · Rowboat & Autumn Maples,twi:1680:340:640:340:Crop D · Swans & Lamp Reflections",
        )
    }

    @Test
    fun render049Greenpoint() {
        renderNamed(
            id = "us/nyc/brooklyn/greenpoint",
            outName = "biome_049_greenpoint_v62_master_proof.png",
            title = "049 · United States · NYC · Brooklyn · Greenpoint (v6.2 · shard-02)",
            friendsSpec =
                "red_fox:0.17:24:62:true,corgi:0.44:24:60:true,tuxedo_cat:0.80:24:60:false",
            cropsSpec =
                "gh:260:70:760:480:Crop A · Midtown & East River Ferry,twi:1180:0:460:520:Crop B · St. Anthony's Spire,gh:1500:130:620:480:Crop C · Polish Bakery & Flowers,twi:1840:130:560:480:Crop D · Flower Buckets & Vinyl",
        )
    }

    @Test
    fun render048Dumbo() {
        renderNamed(
            id = "us/nyc/brooklyn/dumbo",
            outName = "biome_048_dumbo_v62_master_proof.png",
            title = "048 · United States · NYC · Brooklyn · DUMBO (v6.2 · shard-02)",
            friendsSpec =
                "red_fox:0.18:24:62:true,shiba_inu:0.50:24:64:true,tuxedo_cat:0.80:24:60:false",
            cropsSpec =
                "gh:820:20:760:520:Crop A · Bridge Arch & Empire State,twi:0:120:640:500:Crop B · Empire Stores & Roastery,gh:1640:0:720:460:Crop C · Clocktower Loft & Gallery,twi:720:420:960:380:Crop D · Belgian Blocks & Rails",
        )
    }

    @Test
    fun render047Bushwick() {
        renderNamed(
            id = "us/nyc/brooklyn/bushwick",
            outName = "biome_047_bushwick_v62_master_proof.png",
            title = "047 · United States · NYC · Brooklyn · Bushwick (v6.2 · shard-02)",
            friendsSpec =
                "red_fox:0.20:24:62:true,alpaca:0.44:24:64:true,capybara:0.84:24:60:false",
            cropsSpec =
                "gh:0:140:640:480:Crop A · Mural #1 & Roastery,twi:620:80:780:500:Crop B · J/M/Z Train & Festoons,gh:1160:140:660:480:Crop C · Taqueria & Bodega,twi:1760:140:640:480:Crop D · Mural #2 & Vinyl Loft",
        )
    }

    @Test
    fun render046Brooklyn() {
        renderNamed(
            id = "us/nyc/brooklyn",
            outName = "biome_046_brooklyn_v62_master_proof.png",
            title = "046 · United States · NYC · Brooklyn (v6.2 · shard-02)",
            friendsSpec =
                "red_fox:0.21:24:62:true,shiba_inu:0.50:24:62:true,tuxedo_cat:0.81:24:60:false",
            cropsSpec =
                "gh:520:100:680:460:Crop A · Manhattan Bridge & Tower,twi:860:30:720:540:Crop B · Borough Hall Cupola,gh:0:120:600:500:Crop C · Bakery & Bookshop,twi:1720:130:680:500:Crop D · Espresso & Vinyl",
        )
    }

    @Test
    fun render045Riverdale() {
        renderNamed(
            id = "us/nyc/bronx/riverdale",
            outName = "biome_045_riverdale_v62_master_proof.png",
            title = "045 · United States · NYC · Bronx · Riverdale (v6.2 · shard-02)",
            friendsSpec =
                "red_fox:0.15:24:62:true,corgi:0.46:24:60:true,tuxedo_cat:0.78:24:60:false",
            cropsSpec =
                "gh:0:120:620:480:Crop A · Palisades & Henry Hudson,twi:500:100:680:480:Crop B · Wave Hill Pergola & Chairs,gh:1440:140:540:460:Crop C · Victorian Conservatory,twi:1740:60:660:540:Crop D · Tudor Manor & Ivy",
        )
    }

    @Test
    fun render044Bronx() {
        renderNamed(
            id = "us/nyc/bronx",
            outName = "biome_044_bronx_v62_master_proof.png",
            title = "044 · United States · New York City · The Bronx (v6.2)",
            friendsSpec =
                "red_fox:0.15:24:62:true,tuxedo_cat:0.43:24:60:true,corgi:0.73:24:60:false",
            cropsSpec =
                "gh:0:60:640:540:Crop A · Grand Concourse Art Deco,twi:620:140:560:460:Crop B · Elevated 4-Train Viaduct,gh:1140:80:780:520:Crop C · Yankee Stadium Frieze,twi:1860:140:540:520:Crop D · Corner Bodega & Subway",
        )
    }

    @Test
    fun render043Nyc() {
        renderNamed(
            id = "us/nyc",
            outName = "biome_043_nyc_v62_master_proof.png",
            title = "043 · United States · New York City (v6.2)",
            friendsSpec =
                "tuxedo_cat:0.15:24:60:true,red_fox:0.48:24:62:true,corgi:0.79:24:60:false",
            cropsSpec =
                "gh:0:180:660:460:Crop A · Liberty & Staten Island Ferry,twi:500:40:680:520:Crop B · One WTC & West Bridge Tower,gh:1040:40:720:520:Crop C · Woolworth & East Tower,twi:1840:180:560:500:Crop D · Pretzel Cart & Autumn Plane",
        )
    }

    @Test
    fun render042NapaValley() {
        renderNamed(
            id = "us/napa_valley",
            outName = "biome_042_napa_valley_v62_master_proof.png",
            title = "042 · United States · Napa Valley (v6.2)",
            friendsSpec = "alpaca:0.205:24:64:true,red_fox:0.46:24:62:true,corgi:0.73:24:60:false",
            cropsSpec =
                "gh:0:200:640:480:Crop A · Vineyards & Water Tower,twi:820:60:620:540:Crop B · Stone Winery & Barrels,gh:1480:160:660:460:Crop C · Tasting Pergola & Hearth,twi:1720:260:660:420:Crop D · Vines Cypress & Touring Bike",
        )
    }

    @Test
    fun render041Wynwood() {
        renderNamed(
            id = "us/miami/wynwood",
            outName = "biome_041_wynwood_v62_master_proof.png",
            title = "041 · United States · Miami · Wynwood (v6.2)",
            friendsSpec =
                "red_fox:0.11:24:62:true,capybara:0.41:24:62:true,tuxedo_cat:0.80:24:60:false",
            cropsSpec =
                "gh:0:120:640:500:Crop A · Sunburst Gallery Mural,twi:620:80:660:520:Crop B · Op-Art Wave & Coffee Bay,gh:1240:100:640:500:Crop C · Flamingo Mural & Ladder,twi:1840:120:560:520:Crop D · Brick Brewery & Fixie",
        )
    }

    @Test
    fun render040SouthBeach() {
        renderNamed(
            id = "us/miami/south_beach",
            outName = "biome_040_south_beach_v62_master_proof.png",
            title = "040 · United States · Miami · South Beach (v6.2)",
            friendsSpec = "capybara:0.06:24:62:true,red_fox:0.54:24:62:true,corgi:0.81:24:60:false",
            cropsSpec =
                "gh:40:260:640:440:Crop A · Lifeguard Stand & Sand,twi:660:60:620:540:Crop B · Beacon Art Deco Fin,gh:1180:60:680:540:Crop C · Carlyle Aqua & Portholes,twi:1780:100:600:520:Crop D · Flamingo Corner & Cruiser",
        )
    }

    @Test
    fun render039Miami() {
        renderNamed(
            id = "us/miami",
            outName = "biome_039_miami_v62_master_proof.png",
            title = "039 · United States · Miami (v6.2)",
            friendsSpec = "capybara:0.14:24:62:true,red_fox:0.46:24:62:true,corgi:0.73:24:60:false",
            cropsSpec =
                "gh:40:200:680:460:Crop A · Causeway & Yacht Bay,twi:620:40:780:520:Crop B · Miami Tower & Museum,gh:1740:40:640:540:Crop C · Freedom Tower & Cupola,twi:1920:260:480:440:Crop D · Ventanita Cafe & Cruiser",
        )
    }

    @Test
    fun render038Venice() {
        renderNamed(
            id = "us/la/venice",
            outName = "biome_038_venice_v62_master_proof.png",
            title = "038 · United States · Los Angeles · Venice Beach (v6.2)",
            friendsSpec =
                "capybara:0.105:24:62:true,red_fox:0.46:24:62:true,corgi:0.79:24:60:false",
            cropsSpec =
                "gh:40:260:640:440:Crop A · Muscle Beach & Umbrellas,twi:460:120:640:480:Crop B · VENICE Sign & Colonnade,gh:1100:260:620:420:Crop C · Skatepark Bowl & Coping,twi:1720:140:660:520:Crop D · Surf Shop Mural & Cruiser",
        )
    }

    @Test
    fun render037SilverLake() {
        renderNamed(
            id = "us/la/silver_lake",
            outName = "biome_037_silver_lake_v62_master_proof.png",
            title = "037 · United States · Los Angeles · Silver Lake (v6.2)",
            friendsSpec =
                "red_fox:0.10:24:62:true,corgi:0.49:24:60:true,tuxedo_cat:0.84:24:60:false",
            cropsSpec =
                "gh:780:160:820:480:Crop A · Painted Stairs & Reservoir,twi:20:180:660:460:Crop B · Breeze Block & Roastery,gh:1680:200:680:460:Crop C · Vinyl Shop & Florist,twi:580:360:1120:380:Crop D · Purple Jacarandas & Petals",
        )
    }

    @Test
    fun render036SantaMonica() {
        renderNamed(
            id = "us/la/santa_monica",
            outName = "biome_036_santa_monica_v62_master_proof.png",
            title = "036 · United States · Los Angeles · Santa Monica (v6.2)",
            friendsSpec = "capybara:0.25:28:62:true,corgi:0.62:28:60:true,red_fox:0.78:28:62:false",
            cropsSpec =
                "twi:1100:20:640:460:Crop A · Pacific Wheel & LEDs,gh:280:160:580:400:Crop B · Yacht Harbor Arch & Tower,twi:1580:180:720:420:Crop C · Carousel & Arcade,gh:720:400:900:360:Crop D · Surf Pilings & Planks",
        )
    }

    @Test
    fun render035Dtla() {
        renderNamed(
            id = "us/la/downtown",
            outName = "biome_035_dtla_v62_master_proof.png",
            title = "035 · United States · Los Angeles · Downtown LA (v6.2)",
            friendsSpec =
                "red_fox:0.17:18:62:true,corgi:0.48:18:60:true,tuxedo_cat:0.78:18:60:false",
            cropsSpec =
                "gh:20:120:720:480:Crop A · Disney Hall & The Broad,twi:860:20:760:420:Crop B · DTLA Skyline & Eastern Col.,gh:840:240:640:380:Crop C · Angels Flight Funicular,twi:1640:120:740:500:Crop D · Grand Central Market Neon",
        )
    }

    @Test
    fun render034La() {
        renderNamed(
            id = "us/la",
            outName = "biome_034_la_v62_master_proof.png",
            title = "034 · United States · Los Angeles (v6.2)",
            friendsSpec =
                "red_fox:0.19:16:62:true,corgi:0.40:16:60:true,tuxedo_cat:0.90:16:60:false",
            cropsSpec =
                "gh:880:120:760:400:Crop A · Hollywood Sign & Griffith,twi:40:100:820:500:Crop B · Googie Diner & Starburst,gh:1100:460:600:300:Crop C · 1958 Cruiser & Stars,twi:1740:120:640:500:Crop D · Movie Palace & Bougainvillea",
        )
    }

    @Test
    fun render033Honolulu() {
        renderNamed(
            id = "us/honolulu",
            outName = "biome_033_honolulu_v62_master_proof.png",
            title = "033 · United States · Honolulu (v6.2)",
            friendsSpec = "capybara:0.16:34:62:true,corgi:0.45:34:60:true,red_fox:0.90:34:62:false",
            cropsSpec =
                "gh:1220:60:960:460:Crop A · Diamond Head & Rainbow,twi:20:140:800:460:Crop B · Royal Hawaiian & Moana,gh:980:280:660:340:Crop C · Catamaran & Outrigger,twi:1680:280:680:400:Crop D · Shave Ice Rack & Torches",
        )
    }

    @Test
    fun render032Boulder() {
        renderNamed(
            id = "us/denver/boulder",
            outName = "biome_032_boulder_v62_master_proof.png",
            title = "032 · United States · Denver · Boulder (v6.2)",
            friendsSpec = "red_fox:0.13:28:62:true,corgi:0.42:28:60:true,alpaca:0.83:28:64:false",
            cropsSpec =
                "gh:700:30:980:460:Crop A · Flatirons Chautauqua & CU,twi:20:200:680:480:Crop B · Gear Outfitter & Roastery,gh:1680:200:700:480:Crop C · Book Store & Teahouse,twi:840:400:860:380:Crop D · BCycle Planters & Bricks",
        )
    }

    @Test
    fun render031Denver() {
        renderNamed(
            id = "us/denver",
            outName = "biome_031_denver_v62_master_proof.png",
            title = "031 · United States · Denver (v6.2)",
            friendsSpec = "red_fox:0.22:20:62:true,alpaca:0.49:20:64:true,corgi:0.73:20:60:false",
            cropsSpec =
                "gh:460:60:720:500:Crop A · Union Station & Neon,twi:1440:30:680:500:Crop B · Cash Register & Capitol,gh:0:200:540:440:Crop C · Brewery & RTD Train,twi:1840:200:540:440:Crop D · Roastery Festoons & Bike",
        )
    }

    @Test
    fun render030WickerPark() {
        renderNamed(
            id = "us/chicago/wicker_park",
            outName = "biome_030_wicker_park_v62_master_proof.png",
            title = "030 · United States · Chicago · Wicker Park (v6.2)",
            friendsSpec =
                "red_fox:0.17:30:62:true,corgi:0.53:30:60:true,tuxedo_cat:0.68:30:60:false",
            cropsSpec =
                "gh:60:80:520:520:Crop A · Greystone Bay Turret,twi:680:60:580:540:Crop B · Flatiron Arts & LP Sign,gh:1420:80:500:460:Crop C · Coyote Tower & Blue Line,twi:1740:320:620:420:Crop D · Cafe Bistro & Divvy Dock",
        )
    }

    @Test
    fun render029Loop() {
        renderNamed(
            id = "us/chicago/loop",
            outName = "biome_029_loop_v62_master_proof.png",
            title = "029 · United States · Chicago · The Loop (v6.2)",
            friendsSpec =
                "tuxedo_cat:0.20:22:62:true,corgi:0.50:22:60:true,red_fox:0.78:22:62:false",
            cropsSpec =
                "gh:660:160:640:380:Crop A · 4-Car CTA 'L' & Carbide Gold,twi:1320:20:540:540:Crop B · CHICAGO Blade Sign,gh:40:260:640:400:Crop C · Kiosk Clock & Sullivan Arcade,twi:1180:400:860:400:Crop D · Marquee Subway & Wet Asphalt",
        )
    }

    @Test
    fun render028LincolnPark() {
        renderNamed(
            id = "us/chicago/lincoln_park",
            outName = "biome_028_lincoln_park_v62_master_proof.png",
            title = "028 · United States · Chicago · Lincoln Park (v6.2)",
            friendsSpec = "corgi:0.28:28:62:true,red_fox:0.53:28:62:true,capybara:0.78:28:62:false",
            cropsSpec =
                "twi:360:140:540:420:Crop A · Conservatory Palm House,gh:980:160:520:400:Crop B · Honeycomb Pavilion & Ducks,twi:1300:20:540:460:Crop C · Hancock & Gold Coast,gh:260:440:920:320:Crop D · Boardwalk Planks & Leaves",
        )
    }

    @Test
    fun render027Chicago() {
        renderNamed(
            id = "us/chicago",
            outName = "biome_027_chicago_v62_master_proof.png",
            title = "027 · United States · Chicago (v6.2)",
            friendsSpec =
                "corgi:0.26:28:62:true,tuxedo_cat:0.50:28:60:true,red_fox:0.72:28:62:false",
            cropsSpec =
                "gh:400:20:540:440:Crop A · Wrigley Tribune & Willis,twi:1040:60:520:420:Crop B · Marina City Aqua & Hancock,gh:120:360:420:300:Crop C · Cloud Gate Bean & Taxi,twi:1100:280:660:380:Crop D · Bascule Cruise Boat & Cafe",
        )
    }

    @Test
    fun render026Cambridge() {
        renderNamed(
            id = "us/boston/cambridge",
            outName = "biome_026_cambridge_v62_master_proof.png",
            title = "026 · United States · Boston · Cambridge (v6.2)",
            friendsSpec =
                "barn_owl:0.12:32:62:true,red_fox:0.39:32:62:true,tuxedo_cat:0.75:32:60:false",
            cropsSpec =
                "gh:940:0:520:460:Crop A · Memorial Church Spire,twi:460:220:540:440:Crop B · Newsstand & Johnston Gate,gh:140:100:540:420:Crop C · MIT Dome & Crimson Maple,twi:1840:260:540:420:Crop D · Bookshop Bikes & Bricks",
        )
    }

    @Test
    fun render025BeaconHill() {
        renderNamed(
            id = "us/boston/beacon_hill",
            outName = "biome_025_beacon_hill_v62_master_proof.png",
            title = "025 · United States · Boston · Beacon Hill (v6.2)",
            friendsSpec =
                "red_fox:0.35:18:62:true,tuxedo_cat:0.57:18:60:true,barn_owl:0.84:18:62:false",
            cropsSpec =
                "twi:340:300:600:340:Crop A · Antique Bookshop & Awning,gh:780:160:640:440:Crop B · Federalist Bays & Fanlight,twi:1440:0:560:460:Crop C · Gold Dome Ivy & Gaslamp,gh:180:460:920:320:Crop D · Herringbone & River Cobbles",
        )
    }

    @Test
    fun render024Boston() {
        renderNamed(
            id = "us/boston",
            outName = "biome_024_boston_v62_master_proof.png",
            title = "024 · United States · Boston (v6.2)",
            friendsSpec = "red_fox:0.24:28:62:true,barn_owl:0.54:28:62:true,corgi:0.82:28:62:false",
            cropsSpec =
                "gh:940:40:540:460:Crop A · State House Gold Dome,twi:360:40:640:480:Crop B · Prudential Hancock & Hatch,gh:1680:40:560:460:Crop C · Custom House & Zakim,twi:1180:280:680:420:Crop D · Red Line Scull & Bricks",
        )
    }

    @Test
    fun render023SouthCongress() {
        renderNamed(
            id = "us/austin/south_congress",
            outName = "biome_023_south_congress_v62_master_proof.png",
            title = "023 · United States · Austin · South Congress (v6.2)",
            friendsSpec =
                "corgi:0.22:26:62:true,red_fox:0.50:26:62:true,fennec_fox:0.84:26:60:false",
            cropsSpec =
                "gh:160:100:580:520:Crop A · Cowboy Boot & Guitar Shop,twi:860:40:640:480:Crop B · Capitol Vista & Skyline,twi:1180:220:540:440:Crop C · Airstream & Taco Patio,twi:1520:60:760:520:Crop D · Hotel Marquee & Palms",
        )
    }

    @Test
    fun render022Austin() {
        renderNamed(
            id = "us/austin",
            outName = "biome_022_austin_v62_master_proof.png",
            title = "022 · United States · Austin (v6.2)",
            friendsSpec = "corgi:0.28:28:62:true,red_fox:0.54:28:62:true,capybara:0.82:28:62:false",
            cropsSpec =
                "gh:940:40:640:460:Crop A · Frost Jenga & Sixth,twi:620:40:660:460:Crop B · Capitol & Bat Ribbon,gh:280:320:640:440:Crop C · Airstream & Cypresses,twi:960:340:820:420:Crop D · Boardwalk SUP & Trail",
        )
    }

    @Test
    fun render021Jalatlaco() {
        renderNamed(
            id = "mx/oaxaca/jalatlaco",
            outName = "biome_021_jalatlaco_v62_master_proof.png",
            title = "021 · Mexico · Oaxaca · Jalatlaco (v6.2)",
            friendsSpec =
                "axolotl:0.24:28:62:true,tuxedo_cat:0.52:28:60:true,corgi:0.84:28:62:false",
            cropsSpec =
                "gh:360:140:540:480:Crop A · Oaxacan Folk Mural & Calavera,twi:920:100:600:500:Crop B · San Matías & Farolitos,gh:1540:120:660:520:Crop C · Mustard Café & Bougainvillea,twi:460:320:1040:440:Crop D · Piedra Bola & Marigolds",
        )
    }

    @Test
    fun render020Oaxaca() {
        renderNamed(
            id = "mx/oaxaca",
            outName = "biome_020_oaxaca_v62_master_proof.png",
            title = "020 · Mexico · Oaxaca (v6.2)",
            friendsSpec =
                "axolotl:0.24:28:62:true,alpaca:0.50:28:64:true,fennec_fox:0.84:28:60:false",
            cropsSpec =
                "gh:820:60:760:520:Crop A · Santo Domingo & Domes,twi:20:160:620:520:Crop B · Gallery Alebrijes & Tapetes,gh:1740:140:640:540:Crop C · Mezcalería & Bougainvillea,twi:620:280:1140:460:Crop D · Organ Cacti & Cantera Verde",
        )
    }

    @Test
    fun render019RomaNorte() {
        renderNamed(
            id = "mx/cdmx/roma_norte",
            outName = "biome_019_roma_norte_v62_master_proof.png",
            title = "019 · Mexico · Mexico City · Roma Norte (v6.2)",
            friendsSpec =
                "axolotl:0.24:28:62:true,tuxedo_cat:0.55:28:60:true,corgi:0.84:28:62:false",
            cropsSpec =
                "gh:10:60:640:540:Crop A · Blush Casona & Turret,twi:620:40:680:560:Crop B · Casa de las Brujas & Jacaranda,gh:1300:60:600:540:Crop C · Sage Art Deco & Café,twi:1120:320:820:470:Crop D · Vocho Curb & Ciclovía",
        )
    }

    @Test
    fun render018Coyoacan() {
        renderNamed(
            id = "mx/cdmx/coyoacan",
            outName = "biome_018_coyoacan_v62_master_proof.png",
            title = "018 · Mexico · Mexico City · Coyoacán (v6.2)",
            friendsSpec =
                "axolotl:0.20:18:62:true,capybara:0.50:18:62:true,fennec_fox:0.84:18:60:false",
            cropsSpec =
                "gh:10:120:640:520:Crop A · Casa Azul & Bougainvillea,twi:660:100:560:520:Crop B · Kiosco Coyotes & Papel Picado,gh:1160:120:720:520:Crop C · Colonial Arcade & Elote Cart,twi:280:320:960:420:Crop D · Empedrado River Cobbles & Lamps",
        )
    }

    @Test
    fun render017Cdmx() {
        renderNamed(
            id = "mx/cdmx",
            outName = "biome_017_cdmx_v62_master_proof.png",
            title = "017 · Mexico · Mexico City (v6.2)",
            friendsSpec =
                "axolotl:0.28:18:62:true,fennec_fox:0.60:18:60:true,red_fox:0.84:18:62:false",
            cropsSpec =
                "gh:780:10:420:520:Crop A · El Ángel & Glorieta,gh:500:40:440:400:Crop B · Torre Latino & Volcanoes,twi:20:140:580:500:Crop C · Jacaranda Papel Picado & Mansion,twi:1060:220:760:460:Crop D · Taxi Puesto de Flores & Bookshop",
        )
    }

    @Test
    fun render016Kitsilano() {
        renderNamed(
            id = "ca/vancouver/kitsilano",
            outName = "biome_016_kitsilano_v62_master_proof.png",
            title = "016 · Canada · Vancouver · Kitsilano (v6.2)",
            friendsSpec = "capybara:0.22:18:62:true,corgi:0.56:18:62:true,alpaca:0.82:18:64:false",
            cropsSpec =
                "gh:460:200:760:460:Crop A · Kits Pool & Bathhouse,twi:1160:140:680:500:Crop B · Volleyball Lifeguard & Coffee Shack,gh:540:40:760:440:Crop C · Sunset Freighter & Aquabus,twi:460:320:960:420:Crop D · Sand Driftwood & Seawall",
        )
    }

    @Test
    fun render015Gastown() {
        renderNamed(
            id = "ca/vancouver/gastown",
            outName = "biome_015_gastown_v62_master_proof.png",
            title = "015 · Canada · Vancouver · Gastown (v6.2)",
            friendsSpec =
                "tuxedo_cat:0.22:18:60:true,red_fox:0.44:18:62:true,barn_owl:0.82:18:62:false",
            cropsSpec =
                "gh:880:30:620:510:Crop A · Steam Clock & Hotel Europe,twi:20:140:640:520:Crop B · Water St. Bricks & Fire Escapes,gh:1240:60:640:500:Crop C · Fairy Maples & 5-Globe Lamps,twi:720:300:900:440:Crop D · Rain-Slick Herringbone Cobbles",
        )
    }

    @Test
    fun render014Vancouver() {
        renderNamed(
            id = "ca/vancouver",
            outName = "biome_014_vancouver_v62_master_proof.png",
            title = "014 · Canada · Vancouver (v6.2)",
            friendsSpec =
                "capybara:0.24:18:62:true,alpaca:0.56:18:64:true,snow_leopard:0.82:18:62:false",
            cropsSpec =
                "gh:80:40:540:440:Crop A · Lions Gate & Brockton Point,gh:760:30:620:460:Crop B · The Lions & Canada Place,twi:360:70:540:440:Crop C · Harbour Centre & SeaBus,twi:1120:220:640:400:Crop D · Floatplane & Seawall",
        )
    }

    @Test
    fun render013OldPort() {
        renderNamed(
            id = "ca/montreal/old_port",
            outName = "biome_013_old_port_v62_master_proof.png",
            title = "013 · Canada · Montreal · Old Port (v6.2)",
            friendsSpec = "red_fox:0.20:18:62:true,corgi:0.38:18:62:true,barn_owl:0.84:18:60:false",
            cropsSpec =
                "gh:820:20:820:520:Crop A · Bonsecours & Clock Tower,twi:20:120:640:520:Crop B · Rue Saint-Paul Greystones,gh:540:60:640:480:Crop C · Grande Roue & Habitat 67,twi:700:300:880:440:Crop D · Granite Pavés & Bollards",
        )
    }

    @Test
    fun render012MileEnd() {
        renderNamed(
            id = "ca/montreal/mile_end",
            outName = "biome_012_mile_end_v62_master_proof.png",
            title = "012 · Canada · Montreal · Mile End (v6.2)",
            friendsSpec =
                "corgi:0.22:18:62:true,red_fox:0.59:18:62:true,tuxedo_cat:0.84:18:60:false",
            cropsSpec =
                "gh:860:60:720:490:Crop A · Wood-Fired Bagel Shop,twi:20:120:640:520:Crop B · Saint-Michel & Book Cart,gh:1220:50:700:520:Crop C · Van Horne & LP Sign,twi:740:280:900:460:Crop D · Bike Lane & Festoons",
        )
    }

    @Test
    fun render011Montreal() {
        renderNamed(
            id = "ca/montreal",
            outName = "biome_011_montreal_v62_master_proof.png",
            title = "011 · Canada · Montreal (v6.2)",
            friendsSpec =
                "red_fox:0.24:18:62:true,tuxedo_cat:0.54:20:60:true,barn_owl:0.82:18:62:false",
            cropsSpec =
                "gh:720:10:700:520:Crop A · Mount Royal Cross & Oratory,twi:20:120:640:520:Crop B · Triplex & Spiral Stairs,gh:1380:140:780:520:Crop C · Biosphère & Maples,twi:740:280:880:460:Crop D · BIXI Dock & Wet Reflections",
        )
    }

    @Test
    fun render010Ubud() {
        renderNamed(
            id = "id/bali/ubud",
            outName = "biome_010_ubud_v62_master_proof.png",
            title = "010 · Indonesia · Bali · Ubud (v6.2)",
            friendsSpec =
                "capybara:0.24:18:62:true,red_panda:0.52:18:60:true,snow_leopard:0.82:18:62:false",
            cropsSpec =
                "gh:860:10:760:520:Crop A · Candi Bentar & Meru,twi:20:120:640:520:Crop B · Bale & Poleng Pillars,gh:1380:100:780:520:Crop C · Rice Terraces & Palms,twi:620:300:960:440:Crop D · Lotus Pond & Fireflies",
        )
    }

    @Test
    fun render009Alfama() {
        renderNamed(
            id = "pt/lisbon/alfama",
            outName = "biome_009_alfama_v62_master_proof.png",
            title = "009 · Portugal · Lisbon · Alfama (v6.2)",
            friendsSpec =
                "corgi:0.22:44:62:true,tuxedo_cat:0.66:42:60:true,barn_owl:0.86:42:60:false",
            cropsSpec =
                "gh:680:30:920:520:Crop A · Pantheon Bridge & Tram 28,twi:20:140:640:520:Crop B · Azulejo & Bougainvillea,gh:1480:140:680:520:Crop C · Balconies & Festoons,twi:740:300:860:440:Crop D · Calçada & Tram Rails",
        )
    }

    @Test
    fun render008Stowe() {
        renderNamed(
            id = "us/vermont/stowe",
            outName = "biome_008_stowe_v62_master_proof.png",
            title = "008 · United States · Vermont · Stowe (v6.2)",
            friendsSpec =
                "highland_cow:0.22:42:64:true,red_fox:0.55:44:62:true,barn_owl:0.84:42:60:false",
            cropsSpec =
                "gh:940:10:640:540:Crop A · Stowe Church & Mt Mansfield,twi:520:140:640:500:Crop B · Red Covered Bridge & Brook,gh:10:120:640:520:Crop C · General Store & Sugarhouse,twi:1480:120:680:520:Crop D · Farmhouse & Autumn Maples",
        )
    }

    @Test
    fun render007Manly() {
        renderNamed(
            id = "au/sydney/manly/beachfront",
            outName = "biome_007_manly_v62_master_proof.png",
            title = "007 · Australia · Sydney · Manly Beachfront (v6.2)",
            friendsSpec = "capybara:0.24:22:62:true,corgi:0.54:20:60:true,red_fox:0.82:22:62:false",
            cropsSpec =
                "gh:560:70:1040:460:Crop A · Harbour Bridge & Opera,twi:20:120:680:520:Crop B · Boatshed & Surfboards,gh:1480:100:720:480:Crop C · Lighthouse & Gelato,twi:720:320:860:420:Crop D · Pier Pilings & Reflections",
        )
    }

    @Test
    fun render006Gion() {
        renderNamed(
            id = "jp/kyoto/higashiyama/gion",
            outName = "biome_006_gion_v62_master_proof.png",
            title = "006 · Japan · Kyoto · Higashiyama · Gion (v6.2)",
            friendsSpec =
                "shiba_inu:0.22:46:64:true,red_panda:0.52:40:60:true,snow_leopard:0.84:44:62:false",
            cropsSpec =
                "gh:940:10:620:540:Crop A · Yasaka Pagoda & Fuji,twi:20:140:680:540:Crop B · Machiya & Inuyarai,gh:760:260:860:460:Crop C · Canal & Tōrō Lantern,twi:1360:140:840:540:Crop D · Sakura & Noren",
        )
    }

    @Test
    fun render005Marrakech() {
        renderNamed(
            id = "ma/marrakech/medina/jemaa",
            outName = "biome_005_marrakech_v62_master_proof.png",
            title = "005 · Morocco · Marrakech · Jemaa el-Fnaa (v6.2)",
            friendsSpec =
                "fennec_fox:0.18:42:62:true,alpaca:0.78:44:64:false,barn_owl:0.90:40:60:false",
            cropsSpec =
                "gh:900:10:600:520:Crop A · Koutoubia Minaret,twi:200:110:700:540:Crop B · Stork & Orange Cart,gh:840:260:760:480:Crop C · Oasis Fountain & Palms,twi:1440:160:780:540:Crop D · Mint Tea & Lanterns",
        )
    }

    @Test
    fun render004Lauterbrunnen() {
        renderNamed(
            id = "ch/bernese_oberland/lauterbrunnen",
            outName = "biome_004_lauterbrunnen_v62_master_proof.png",
            title = "004 · Switzerland · Bernese Oberland · Lauterbrunnen (v6.2)",
            friendsSpec =
                "alpaca:0.28:46:66:true,highland_cow:0.62:48:64:false,snow_leopard:0.89:44:62:false",
            cropsSpec =
                "gh:800:20:760:540:Crop A · Staubbach & Mist Rainbow,twi:0:80:680:520:Crop B · Gondola & Church,gh:1360:190:920:540:Crop C · Chalets & Simmental Cow,twi:780:340:760:460:Crop D · Stream & Footbridge",
        )
    }

    @Test
    fun render003ParkSlope() {
        renderNamed(
            id = "us/nyc/brooklyn/park_slope",
            outName = "biome_003_park_slope_v62_master_proof.png",
            title = "003 · New York City · Brooklyn · Park Slope (v6.2)",
            friendsSpec =
                "corgi:0.18:44:62:true,barn_owl:0.56:46:64:false,cottontail_rabbit:0.84:42:58:false",
            cropsSpec =
                "gh:1540:20:700:540:Crop A · Grand Army Plaza Arch,twi:20:100:680:540:Crop B · Brownstone Interiors & Stoops,gh:1340:170:860:540:Crop C · Park Fence & Autumn Canopy,twi:460:220:880:490:Crop D · Little Library & Bluestone",
        )
    }

    @Test
    fun render002Midtown() {
        renderNamed(
            id = "us/nyc/manhattan/midtown",
            outName = "biome_002_midtown_v62_master_proof.png",
            title = "002 · New York City · Manhattan · Midtown (v6.2)",
            friendsSpec =
                "red_fox:0.32:44:64:true,shiba_inu:0.57:46:62:false,tuxedo_cat:0.89:12:58:false",
            cropsSpec =
                "gh:460:10:660:540:Crop A · Empire & Chrysler,twi:0:110:560:520:Crop B · Broadway Marquee,twi:1840:180:560:460:Crop C · Diner & Glass Tower,twi:1200:340:880:460:Crop D · Subway & Taxi",
        )
    }

    private fun renderNamed(
        id: String,
        outName: String,
        title: String,
        friendsSpec: String,
        cropsSpec: String,
    ) {
        if (!outputDir.exists()) return
        val scene = store.byId(id) ?: return
        val outFile = File(outputDir, outName)
        renderSheet(scene, outFile, title, friendsSpec, cropsSpec)
        assertTrue(outFile.isFile && outFile.length() > 300_000L)
    }

    @Test
    fun renderRequestedPlaceProof() {
        val id = System.getProperty("vipi.placeSceneId") ?: return
        val outName = System.getProperty("vipi.proofOut") ?: return
        val title = System.getProperty("vipi.title") ?: id
        val friendsSpec =
            System.getProperty("vipi.friends")
                ?: "red_fox:0.24:44:64:true,alpaca:0.52:46:66:true,capybara:0.84:42:60:false"
        val cropsSpec =
            System.getProperty("vipi.crops")
                ?: "gh:460:20:760:560:Crop A · Landmarks,twi:0:110:560:520:Crop B · Left Detail,gh:1420:140:780:560:Crop C · Right Detail,twi:920:300:780:490:Crop D · Light Pools"
        if (!outputDir.exists()) return
        val scene = store.byId(id)
        assertNotNull("Missing scene $id in place-scenes-v1.json.gz", scene)
        val outFile = File(outName)
        renderSheet(scene!!, outFile, title, friendsSpec, cropsSpec)
        assertTrue(outFile.isFile && outFile.length() > 300_000L)
    }

    private fun newCanvas(w: Int, h: Int): Pair<BufferedImage, Graphics2D> {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(
            RenderingHints.KEY_TEXT_ANTIALIASING,
            RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB,
        )
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        return img to g
    }

    private fun renderSheet(
        scene: HorizonPlaceScene,
        outFile: File,
        title: String,
        friendsSpec: String,
        cropsSpec: String,
    ) {
        val w = 2400
        val h = 2360
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)

        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 50)
        g.drawString(title, 64, 78)
        g.color = Color(0x745E64)
        g.font = Font("Lato", Font.PLAIN, 18)
        g.drawString(
            "${scene.totalPrimitives()} lineless gouache primitives · 8 parallax layers · Golden Hour & Blue Hour + 4× 2.5× detail inspection crops",
            64,
            110,
        )
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 130, w - 128, 1)

        val panelW = 2272.0
        val panelH = panelW * scene.viewBoxH / scene.viewBoxW
        drawWidePanel(g, scene, 64.0, 158.0, panelW, panelH, isTwilight = false, friendsSpec)
        drawPanelLabel(g, 64, 158 + panelH.toInt() + 26, "Golden Hour · 17:45", scene.subtitle)

        val p2Y = 158.0 + panelH + 48.0
        drawWidePanel(g, scene, 64.0, p2Y, panelW, panelH, isTwilight = true, friendsSpec)
        drawPanelLabel(
            g,
            64,
            (p2Y + panelH).toInt() + 26,
            "Blue Hour · 20:15",
            "Lit interiors, conical lamp pools, reflections & grounded Mirror friends",
        )

        val cropY = p2Y + panelH + 54.0
        val cropW = (panelW - 60.0) / 4.0
        val cropH = 440.0
        val twiMaster = renderSceneImage(scene, 2400, 800, isTwilight = true, friendsSpec)
        val ghMaster = renderSceneImage(scene, 2400, 800, isTwilight = false, friendsSpec)

        val crops = cropsSpec.split(",")
        crops.take(4).forEachIndexed { idx, spec ->
            val p = spec.split(":")
            if (p.size >= 6) {
                val src = if (p[0] == "twi") twiMaster else ghMaster
                drawZoomCrop(
                    g,
                    src,
                    p[1].toInt(),
                    p[2].toInt(),
                    p[3].toInt(),
                    p[4].toInt(),
                    64.0 + idx * (cropW + 20.0),
                    cropY,
                    cropW,
                    cropH,
                    p[5],
                )
            }
        }
        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun renderSceneImage(
        scene: HorizonPlaceScene,
        w: Int,
        h: Int,
        isTwilight: Boolean,
        friendsSpec: String,
    ): BufferedImage {
        val (img, g) = newCanvas(w, h)
        drawSceneCore(g, scene, 0.0, 0.0, w.toDouble(), h.toDouble(), isTwilight, friendsSpec)
        g.dispose()
        return img
    }

    private fun drawWidePanel(
        g: Graphics2D,
        scene: HorizonPlaceScene,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        isTwilight: Boolean,
        friendsSpec: String,
    ) {
        val cg = g.create() as Graphics2D
        cg.clip(RoundRectangle2D.Double(x, y, w, h, 20.0, 20.0))
        drawSceneCore(cg, scene, x, y, w, h, isTwilight, friendsSpec)
        cg.dispose()
    }

    private fun drawSceneCore(
        g: Graphics2D,
        scene: HorizonPlaceScene,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        isTwilight: Boolean,
        friendsSpec: String,
    ) {
        if (isTwilight) {
            fillSky(g, x, y, w, h, Color(0x1C183A), Color(0x4E3B68), Color(0xCC7B70))
            drawStars(g, x, y, w, h * 0.44)
        } else {
            fillSky(g, x, y, w, h, Color(0x5573A0), Color(0xC98D88), Color(0xFDE0B4))
        }
        val nightGlow = if (isTwilight) 1.0f else 0.24f
        val scX = w / scene.viewBoxW.coerceAtLeast(1f)
        val scY = h / scene.viewBoxH.coerceAtLeast(1f)
        val sg = g.create() as Graphics2D
        try {
            sg.translate(x, y)
            sg.scale(scX, scY)
            for (layer in store.layerOrder) {
                val la = if (layer == "lit_night") nightGlow else 1.0f
                if (la <= 0.005f) continue
                for (prim in scene.layerPrimitives(layer)) {
                    drawPrim(sg, prim, la)
                }
            }
            if (isTwilight) {
                sg.color = Color(0x181434).let { Color(it.red, it.green, it.blue, 28) }
                sg.fill(
                    Rectangle2D.Double(
                        0.0,
                        0.0,
                        scene.viewBoxW.toDouble(),
                        scene.viewBoxH.toDouble(),
                    )
                )
            }
        } finally {
            sg.dispose()
        }

        val phase = if (isTwilight) HorizonSkyPhase.TWILIGHT else HorizonSkyPhase.GOLDEN_HOUR
        val groundPxY = y + scene.groundY * scY
        friendsSpec.split(",").forEachIndexed { idx, spec ->
            val p = spec.split(":")
            if (p.size < 5) return@forEachIndexed
            val fx = x + w * p[1].toDouble()
            val fy = groundPxY + p[2].toDouble() * scY
            val fh = p[3].toDouble() * scY
            val right = p[4].toBoolean()
            g.color = Color(24, 14, 24, if (isTwilight) 92 else 74)
            g.fill(
                Path2D.Double().apply {
                    moveTo(fx - 12 * scX, fy - 1 * scY)
                    lineTo(fx + 12 * scX, fy - 1 * scY)
                    lineTo(fx + 28 * scX, fy + 7 * scY)
                    lineTo(fx + 4 * scX, fy + 9 * scY)
                    closePath()
                }
            )
            g.color = Color(18, 12, 20, 118)
            g.fill(Ellipse2D.Double(fx - 11 * scX, fy - 3 * scY, 22 * scX, 5.5 * scY))
            if (isTwilight) {
                g.paint =
                    RadialGradientPaint(
                        fx.toFloat(),
                        (fy - fh * 0.45).toFloat(),
                        (fh * 0.72).toFloat(),
                        floatArrayOf(0f, 1f),
                        arrayOf(Color(0x46FFD888, true), Color(0x00FFD888, true)),
                    )
                g.fill(Ellipse2D.Double(fx - fh * 0.72, fy - fh * 1.15, fh * 1.44, fh * 1.44))
            }
            HorizonV3MirrorComposite.drawMirrorPromenadeFriend(
                g,
                p[0],
                "walk",
                fx,
                fy,
                fh,
                right,
                160L + idx * 160L,
                null,
                HorizonV3ScenePainter.paletteFor(phase),
                false,
            )
        }
    }

    private fun drawZoomCrop(
        g: Graphics2D,
        src: BufferedImage,
        srcX: Int,
        srcY: Int,
        srcW: Int,
        srcH: Int,
        dx: Double,
        dy: Double,
        dw: Double,
        dh: Double,
        title: String,
    ) {
        val cg = g.create() as Graphics2D
        cg.clip(RoundRectangle2D.Double(dx, dy, dw, dh, 16.0, 16.0))
        cg.drawImage(
            src,
            dx.toInt(),
            dy.toInt(),
            (dx + dw).toInt(),
            (dy + dh).toInt(),
            srcX,
            srcY,
            srcX + srcW,
            srcY + srcH,
            null,
        )
        cg.dispose()
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 22)
        g.drawString(title, dx.toInt() + 4, (dy + dh + 28).toInt())
    }

    private fun drawPanelLabel(g: Graphics2D, x: Int, y: Int, title: String, sub: String) {
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 24)
        g.drawString(title, x + 4, y)
        val tw = g.fontMetrics.stringWidth(title)
        g.color = Color(0x7B666B)
        g.font = Font("Lato", Font.PLAIN, 15)
        g.drawString(sub, x + tw + 26, y - 2)
    }

    private fun drawStars(g: Graphics2D, x: Double, y: Double, w: Double, h: Double) {
        for (i in 0..64) {
            val sx = x + ((i * 211 + 47) % w.toInt())
            val sy = y + 8 + ((i * 97 + 19) % h.toInt())
            val r = if (i % 7 == 0) 2.4 else 1.4
            g.color = Color(255, 248, 228, if (i % 7 == 0) 215 else 120)
            g.fill(Ellipse2D.Double(sx, sy, r, r))
        }
    }

    private fun fillSky(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        top: Color,
        mid: Color,
        bot: Color,
    ) {
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                y.toFloat(),
                x.toFloat(),
                (y + h).toFloat(),
                floatArrayOf(0f, 0.45f, 1f),
                arrayOf(top, mid, bot),
            )
        g.fill(Rectangle2D.Double(x, y, w, h))
    }

    private fun drawPrim(g: Graphics2D, p: HorizonPackPrimitive, alphaScale: Float) {
        val a = (p.alpha * alphaScale).coerceIn(0f, 1f)
        if (a <= 0.004f) return
        val paint = p.gradient?.let { toPaint(it, a) }
        val col = if (paint == null) p.fillHex?.let { hexToColor(it, a) } else null
        if (paint == null && col == null) return
        if (paint != null) g.paint = paint else g.color = col!!
        when (p) {
            is HorizonPackPrimitive.Rect ->
                if (p.rx > 0f)
                    g.fill(
                        RoundRectangle2D.Double(
                            p.x.toDouble(),
                            p.y.toDouble(),
                            p.w.toDouble(),
                            p.h.toDouble(),
                            p.rx * 2.0,
                            p.rx * 2.0,
                        )
                    )
                else
                    g.fill(
                        Rectangle2D.Double(
                            p.x.toDouble(),
                            p.y.toDouble(),
                            p.w.toDouble(),
                            p.h.toDouble(),
                        )
                    )
            is HorizonPackPrimitive.Ellipse ->
                g.fill(
                    Ellipse2D.Double(
                        (p.cx - p.rx).toDouble(),
                        (p.cy - p.ry).toDouble(),
                        p.rx * 2.0,
                        p.ry * 2.0,
                    )
                )
            is HorizonPackPrimitive.Path -> g.fill(toPath(p.d))
        }
    }

    private fun toPaint(gr: HorizonPackGradient, alphaScale: Float): Paint? {
        if (gr.stops.size < 2) return null
        val sorted = gr.stops.sortedBy { it.offset }
        val fracs = FloatArray(sorted.size) { sorted[it].offset.coerceIn(0f, 1f) }
        val cols =
            Array(sorted.size) {
                hexToColor(sorted[it].hex, (sorted[it].alpha * alphaScale).coerceIn(0f, 1f))
                    ?: Color(0, 0, 0, 0)
            }
        return if (gr.isRadial) {
            RadialGradientPaint(gr.x0, gr.y0, gr.radius.coerceAtLeast(0.5f), fracs, cols)
        } else {
            val x1 = if (gr.x0 == gr.x1 && gr.y0 == gr.y1) gr.x0 + 1f else gr.x1
            LinearGradientPaint(gr.x0, gr.y0, x1, gr.y1, fracs, cols)
        }
    }

    private fun hexToColor(hex: String, alpha: Float): Color? {
        val s = hex.trim().removePrefix("#")
        if (s.length != 6) return null
        val rgb = s.toIntOrNull(16) ?: return null
        return Color(
            (rgb shr 16) and 0xFF,
            (rgb shr 8) and 0xFF,
            rgb and 0xFF,
            (alpha.coerceIn(0f, 1f) * 255).toInt(),
        )
    }

    private fun toPath(d: String): Path2D.Double {
        val toks =
            Regex("[A-Za-z]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")
                .findAll(d)
                .map { it.value }
                .toList()
        val path = Path2D.Double()
        var i = 0
        var cmd = ' '
        var cx = 0.0
        var cy = 0.0
        var sx = 0.0
        var sy = 0.0
        fun next(): Double? = if (i < toks.size) toks[i++].toDoubleOrNull() else null
        while (i < toks.size) {
            val t = toks[i]
            if (t.length == 1 && t[0].isLetter()) {
                cmd = t[0]
                i++
            }
            val rel = cmd.isLowerCase()
            when (cmd.uppercaseChar()) {
                'M' -> {
                    val x = (next() ?: break) + if (rel) cx else 0.0
                    val y = (next() ?: break) + if (rel) cy else 0.0
                    path.moveTo(x, y)
                    cx = x
                    cy = y
                    sx = x
                    sy = y
                    cmd = if (rel) 'l' else 'L'
                }
                'L' -> {
                    val x = (next() ?: break) + if (rel) cx else 0.0
                    val y = (next() ?: break) + if (rel) cy else 0.0
                    path.lineTo(x, y)
                    cx = x
                    cy = y
                }
                'H' -> {
                    cx = (next() ?: break) + if (rel) cx else 0.0
                    path.lineTo(cx, cy)
                }
                'V' -> {
                    cy = (next() ?: break) + if (rel) cy else 0.0
                    path.lineTo(cx, cy)
                }
                'Q' -> {
                    val ox = if (rel) cx else 0.0
                    val oy = if (rel) cy else 0.0
                    val x1 = (next() ?: break) + ox
                    val y1 = (next() ?: break) + oy
                    val x = (next() ?: break) + ox
                    val y = (next() ?: break) + oy
                    path.quadTo(x1, y1, x, y)
                    cx = x
                    cy = y
                }
                'C' -> {
                    val ox = if (rel) cx else 0.0
                    val oy = if (rel) cy else 0.0
                    val x1 = (next() ?: break) + ox
                    val y1 = (next() ?: break) + oy
                    val x2 = (next() ?: break) + ox
                    val y2 = (next() ?: break) + oy
                    val x = (next() ?: break) + ox
                    val y = (next() ?: break) + oy
                    path.curveTo(x1, y1, x2, y2, x, y)
                    cx = x
                    cy = y
                }
                'Z' -> {
                    path.closePath()
                    cx = sx
                    cy = sy
                }
                else -> i++
            }
        }
        return path
    }
}
