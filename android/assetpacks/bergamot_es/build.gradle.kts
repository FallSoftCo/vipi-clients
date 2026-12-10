plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_es")
    dynamicDelivery { deliveryType.set("on-demand") }
}
