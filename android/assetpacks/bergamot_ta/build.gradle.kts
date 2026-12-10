plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_ta")
    dynamicDelivery { deliveryType.set("on-demand") }
}
