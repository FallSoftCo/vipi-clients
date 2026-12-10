plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_sq")
    dynamicDelivery { deliveryType.set("on-demand") }
}
