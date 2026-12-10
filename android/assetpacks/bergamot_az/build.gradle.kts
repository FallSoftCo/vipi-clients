plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_az")
    dynamicDelivery { deliveryType.set("on-demand") }
}
