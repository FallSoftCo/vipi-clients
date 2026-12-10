plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_ru")
    dynamicDelivery { deliveryType.set("on-demand") }
}
