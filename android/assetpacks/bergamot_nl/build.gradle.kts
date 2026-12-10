plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_nl")
    dynamicDelivery { deliveryType.set("on-demand") }
}
