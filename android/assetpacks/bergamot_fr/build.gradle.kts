plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_fr")
    dynamicDelivery { deliveryType.set("on-demand") }
}
