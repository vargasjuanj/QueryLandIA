FROM public.ecr.aws/amazonlinux/amazonlinux:2023-minimal

# Official AWS Emulator (https://github.com/aws/aws-emulator, CC0, no token required)
# Pass --build-arg AWS_EMULATOR_ARCH=aarch64 when building on ARM64
ARG AWS_EMULATOR_ARCH=x86_64
ADD https://downloads.aws.com/aws-emulator/packages/aws-emulator/LTS/latest/aws-emulator-${AWS_EMULATOR_ARCH}.rpm /tmp/aws-emulator.rpm

RUN rpm -i /tmp/aws-emulator.rpm && rm -f /tmp/aws-emulator.rpm \
    && mkdir -p /home/emulator/.aws/emulator && chown -R 1000:1000 /home/emulator

USER 1000
ENV HOME=/home/emulator
EXPOSE 9297

ENTRYPOINT ["aws-emulator"]
CMD ["-b", "0.0.0.0", "-p", "9297", "-a", "off", "-t", "off"]
