plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_he")
    dynamicDelivery { deliveryType.set("on-demand") }
}
