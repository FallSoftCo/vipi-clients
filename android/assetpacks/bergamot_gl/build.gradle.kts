plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_gl")
    dynamicDelivery { deliveryType.set("on-demand") }
}
