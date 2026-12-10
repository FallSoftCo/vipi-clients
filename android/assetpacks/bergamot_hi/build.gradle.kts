plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_hi")
    dynamicDelivery { deliveryType.set("on-demand") }
}
