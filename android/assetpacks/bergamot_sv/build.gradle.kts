plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_sv")
    dynamicDelivery { deliveryType.set("on-demand") }
}
