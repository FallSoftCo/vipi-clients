plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_ms")
    dynamicDelivery { deliveryType.set("on-demand") }
}
