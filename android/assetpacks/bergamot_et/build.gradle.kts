plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_et")
    dynamicDelivery { deliveryType.set("on-demand") }
}
