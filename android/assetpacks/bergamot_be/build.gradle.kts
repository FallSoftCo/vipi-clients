plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_be")
    dynamicDelivery { deliveryType.set("on-demand") }
}
