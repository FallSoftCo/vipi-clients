plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_th")
    dynamicDelivery { deliveryType.set("on-demand") }
}
