plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_kn")
    dynamicDelivery { deliveryType.set("on-demand") }
}
