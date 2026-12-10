plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_sk")
    dynamicDelivery { deliveryType.set("on-demand") }
}
