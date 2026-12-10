plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_sr")
    dynamicDelivery { deliveryType.set("on-demand") }
}
