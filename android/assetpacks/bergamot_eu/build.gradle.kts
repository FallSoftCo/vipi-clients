plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_eu")
    dynamicDelivery { deliveryType.set("on-demand") }
}
