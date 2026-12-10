plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_ko")
    dynamicDelivery { deliveryType.set("on-demand") }
}
