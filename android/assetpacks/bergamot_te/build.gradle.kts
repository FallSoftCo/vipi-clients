plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_te")
    dynamicDelivery { deliveryType.set("on-demand") }
}
