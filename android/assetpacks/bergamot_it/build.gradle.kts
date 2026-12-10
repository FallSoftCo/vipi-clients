plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_it")
    dynamicDelivery { deliveryType.set("on-demand") }
}
