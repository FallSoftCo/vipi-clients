plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_cs")
    dynamicDelivery { deliveryType.set("on-demand") }
}
