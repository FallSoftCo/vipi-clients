plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_sl")
    dynamicDelivery { deliveryType.set("on-demand") }
}
