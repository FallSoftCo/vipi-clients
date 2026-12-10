plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_fi")
    dynamicDelivery { deliveryType.set("on-demand") }
}
