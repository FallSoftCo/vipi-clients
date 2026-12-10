plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_af")
    dynamicDelivery { deliveryType.set("on-demand") }
}
