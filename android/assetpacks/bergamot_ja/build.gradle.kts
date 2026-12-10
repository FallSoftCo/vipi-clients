plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_ja")
    dynamicDelivery { deliveryType.set("on-demand") }
}
