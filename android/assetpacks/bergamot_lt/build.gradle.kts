plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_lt")
    dynamicDelivery { deliveryType.set("on-demand") }
}
