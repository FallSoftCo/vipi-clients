plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_ur")
    dynamicDelivery { deliveryType.set("on-demand") }
}
