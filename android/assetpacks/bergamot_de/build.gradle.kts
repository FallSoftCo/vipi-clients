plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_de")
    dynamicDelivery { deliveryType.set("on-demand") }
}
