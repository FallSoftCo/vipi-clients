plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_fa")
    dynamicDelivery { deliveryType.set("on-demand") }
}
