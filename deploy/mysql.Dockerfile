FROM scratch AS runtime-rpms
ADD --checksum=sha256:4a83bf63354bba5c222b072f98aefcb37d217a28510df32c34920e5e72918658 https://yum.oracle.com/repo/OracleLinux/OL9/baseos/latest/x86_64/getPackage/glib2-2.68.4-29.el9_9.2.x86_64.rpm /runtime-rpms/glib2-2.68.4-29.el9_9.2.x86_64.rpm
ADD --checksum=sha256:cbf291f55a8742b6176d6ff8dc9bfe580f23612c93fe3c7407271d1a53cc3f52 https://yum.oracle.com/repo/OracleLinux/OL9/baseos/latest/x86_64/getPackage/gnupg2-2.3.3-6.el9_9.x86_64.rpm /runtime-rpms/gnupg2-2.3.3-6.el9_9.x86_64.rpm
ADD --checksum=sha256:94288bd06c95526f4ab4db902c00778dea12386fd7b0b9ec92ffd34218b247bf https://yum.oracle.com/repo/OracleLinux/OL9/baseos/latest/x86_64/getPackage/libzstd-1.5.5-1.el9_9.1.x86_64.rpm /runtime-rpms/libzstd-1.5.5-1.el9_9.1.x86_64.rpm
ADD --checksum=sha256:a43e19eabea6162c627920573aa0356a88443ea8228c07d65a631cac4e1346ec https://yum.oracle.com/repo/OracleLinux/OL9/baseos/latest/x86_64/getPackage/openssl-3.5.10-1.0.1.el9_9.x86_64.rpm /runtime-rpms/openssl-3.5.10-1.0.1.el9_9.x86_64.rpm
ADD --checksum=sha256:697a7a06d1b884a2f945645edcc749fdde017f4464fd3c14f0a5408cccaf7f17 https://yum.oracle.com/repo/OracleLinux/OL9/baseos/latest/x86_64/getPackage/openssl-libs-3.5.10-1.0.1.el9_9.x86_64.rpm /runtime-rpms/openssl-libs-3.5.10-1.0.1.el9_9.x86_64.rpm
ADD --checksum=sha256:0ad7732acc9c5d38250b79bcbcf3550a6a9f922238894673d92dbc1a2de2bc38 https://yum.oracle.com/repo/OracleLinux/OL9/baseos/latest/x86_64/getPackage/rpm-4.16.1.3-45.el9_9.x86_64.rpm /runtime-rpms/rpm-4.16.1.3-45.el9_9.x86_64.rpm
ADD --checksum=sha256:31c2c1d86a4ac901f3be9b1b97d51d639b9854af0d9c6eb7b111a98ceafd2cde https://yum.oracle.com/repo/OracleLinux/OL9/baseos/latest/x86_64/getPackage/rpm-libs-4.16.1.3-45.el9_9.x86_64.rpm /runtime-rpms/rpm-libs-4.16.1.3-45.el9_9.x86_64.rpm
ADD --checksum=sha256:b03b465e102b068b95c59be1972aad94290a84d962412bce86b4cec170a655f7 https://yum.oracle.com/repo/OracleLinux/OL9/baseos/latest/x86_64/getPackage/zstd-1.5.5-1.el9_9.1.x86_64.rpm /runtime-rpms/zstd-1.5.5-1.el9_9.1.x86_64.rpm

FROM mysql:8.4.13.1@sha256:32e5836cf9530d670b55a27114f647c7d6bca27efacb87b47f83b41e7362c378
ARG SOURCE_REVISION=unknown
LABEL org.opencontainers.image.revision=$SOURCE_REVISION
# Upgrade the fixed BaseOS packages together to preserve their cross-package dependencies.
RUN --mount=from=runtime-rpms,source=/runtime-rpms,target=/runtime-rpms,ro rpm --checksig /runtime-rpms/*.rpm \
    && rpm -Uvh /runtime-rpms/*.rpm
