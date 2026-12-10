plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_ca")
    dynamicDelivery { deliveryType.set("on-demand") }
}
