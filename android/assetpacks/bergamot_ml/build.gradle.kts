plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_ml")
    dynamicDelivery { deliveryType.set("on-demand") }
}
