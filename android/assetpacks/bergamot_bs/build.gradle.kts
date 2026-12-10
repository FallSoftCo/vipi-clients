plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_bs")
    dynamicDelivery { deliveryType.set("on-demand") }
}
