plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_zh")
    dynamicDelivery { deliveryType.set("on-demand") }
}
